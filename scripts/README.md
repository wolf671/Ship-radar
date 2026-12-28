# scripts

- `start.ps1`: what `start.bat` runs. `start.sh` in the project folder does the same steps for Mac and Linux.
- `check-all.ps1`, `check-all.sh`: every test and lint, and a secret scan, in the containers of `check-all.yml`.
- `measure-coverage.py`: counts the ships that Open Waters AIS hears in six areas, and writes `docs/COVERAGE.md`. Needs Python 3.9 and curl.
- `schema-doc.sh`: regenerates `docs/SCHEMA.md`, with the stack running.
