# admin-ui

Placeholder for the React/Redux admin UI; Story 1.7 (themed admin shell with sign-in) replaces it. Until then `package.json` has a no-op `build` script so the CI workflows have a real step to run (`npm ci --ignore-scripts`, `npm run build`). `package-lock.json` is committed; keep it current with `npm install --package-lock-only --ignore-scripts` whenever dependencies change.
