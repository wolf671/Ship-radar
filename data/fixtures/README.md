# data/fixtures

Recorded or made-up answers of the signal sources, used when `DEMO_MODE=offline` and by the tests. The name of each file is the
name of its source. Origin, licence and credits: [DATA_SOURCES.md](../../docs/DATA_SOURCES.md#files-in-datafixtures).

- `open-meteo.json`, `gdacs.json`, `portwatch.json`: recorded, `REPLAY`
- `gdelt.json`: made up, `SYNTHETIC`

The shared cases that keep the Python and Java rule scorers equal are in `contracts/test-vectors`.
