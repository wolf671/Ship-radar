# web

Angular 22 app: live map, vessel list, ports, highest risk, and service status. Port 4200. Talks only to backend, and gets
map tiles from OpenFreeMap. `npm start` passes `/api` to backend on port 8080.

- `src/app/core`: API client and models, live stream, settings, error messages
- `src/app/shared`: badges, pipes, empty and loading states
- `src/app/features`: one folder per page. `ask` is a placeholder until backend has the endpoint
- `public/assets/config.json`: map style address and timeout
