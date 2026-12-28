# Security

What protects the app, above all the parts that use an LLM or run generated SQL. There is no login: keep all services bound to localhost.

## Checked by tests

| Point | Test |
|---|---|
| No secrets in any commit | gitleaks in `scripts/check-all` |
| Actuator shows only health and the version | `ShipRadarApplicationTest` |
| No CORS, except for `http://localhost:4200` in the profile `dev`, which no container uses | `ShipRadarApplicationTest`, `DevCorsConfigurationTest` |
| `app_readonly`, `bi_reader` and `ml_reader` can only read, in all schemas | `ShipRadarApplicationTest`, `ReadOnlyReportingDatabaseTest` |

## API key

- `ANTHROPIC_API_KEY` is read from `.env` and given only to the ml container. Backend, web and the browser never get it.
- ml keeps it as a secret value and logs only the type and status code of an error, never its text.
- Without a key, with `LLM_PROVIDER=none` or with `DEMO_MODE=offline`, ml uses templates and contacts nobody.

## Open Waters AIS

- `OPENWATERS_CONTACT` is personal data if it is an email address. It goes only to ais.openwaters.io, and only when you fill it in. `OPENWATERS_TOKEN` goes there
  too. Both stay in backend: no answer of the API, no log and no page contains them. Redirects are not followed.
- Names and destinations of ships are untrusted text. The usual cleaning applies, and an unknown receiver name is shown as text.
- Positions of these ships do not leave through CSV files, BI tools or generated SQL.

## What goes to Anthropic, only with a key

| Feature | Sent | Not sent |
|---|---|---|
| Explanation, for MEDIUM and HIGH when a panel opens | Ship name, destination, score details | Position, MMSI |
| News tags, once per headline | Headline and website | |
| Questions other than the eight known ones | The question, names of views and columns | Query results |

## Generated SQL

The SQL is untrusted, whoever wrote it: an LLM can be wrong or be talked into something. ml only writes it. Backend checks and runs it.

1. **`SqlGuard`** parses the query with JSqlParser and refuses everything it does not know.
   - One plain SELECT of at most 4,000 characters over the seven `reporting` views. `WITH` only when each part is a SELECT.
   - No comments, semicolons, UNION, `SELECT INTO`, row locks, table functions or system columns.
   - Functions and types come from a list of allowed ones. So `pg_sleep`, `pg_read_file`, `dblink`, `lo_*` and `set_config` are refused, as is
     every function that nobody thought of.
   - What runs is the parsed query written out again, not the original text.
2. **The role `app_readonly`** can SELECT from these seven views and nothing else, not even the tables behind them. Backend logs in as this
   role with its own two connections. It does not use `SET ROLE`, which a query could undo.
   - Backend sets a random password when it first needs the login, and keeps it in memory only. Two backends on one database would lock each
     other out.
3. **Limits:** read-only transaction, 5 seconds, 500 rows, 10 MB per answer, 100 MB of temporary files.
4. **Log:** every question is in `audit_log` with its SQL and outcome, refused ones too:
   `SELECT changed_at, new_data FROM audit_log WHERE table_name = 'ask' ORDER BY changed_at DESC`

Tests attack each layer alone: `SqlGuardTest`, and `ReadOnlyReportingDatabaseTest`, which goes past the guard.

## Reports and BI tools

- `bi_reader`, for Power BI and Metabase, can SELECT from the same seven views and nothing else. It can log in only while `BI_READER_PASSWORD` is set.
  Limits: 60 seconds per query, 1 GB of temporary files, 20 connections. A session can lift the first one, but not its missing rights.
- `/api/v1/reports/{view}.csv` knows seven names. Any other returns 404 and never reaches the SQL.
- Text in a CSV that starts with `=`, `+`, `-` or `@` gets an apostrophe in front, because ships choose their own names and a spreadsheet would run it.
- Metabase is off by default, listens on this computer only and has its own login. It stores the password of `bi_reader` in its volume.

## Prompt injection

Ship names, destinations, headlines and questions are written by strangers. They are sent as data in the user message, never in the
instructions, and the instructions say to ignore requests inside them. That is not a guarantee, so the answer is limited too:

- News tags must fit a fixed schema: known places and categories, a severity from 0 to 1, and exactly the requested ids. Otherwise the keyword
  rules answer.
- An explanation has at most 30 words, and web shows it as text with a note that an AI wrote it. It never changes a score.
- Generated SQL passes the checks above, whatever the question says.

## Remaining risks

- A crafted headline can still get a wrong category or severity. News adds at most 8.5 points to a score with the default weights.
- An explanation or a query can be wrong. The Ask page therefore shows the SQL.
- `audit_log` keeps the questions of users without a time limit. Do not type personal data into them.
- There is no rate limit. Add one, and a login, before the services are reachable by others: every question can cost money.
- Backend connects as the owner of the database, a superuser in the Compose setup. Only `/ask` uses the restricted role.
