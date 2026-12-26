// Where the backend is. With `npm start` it is http://localhost:8080 (point the app at another
// instance with e.g. REACT_APP_API_URL=http://localhost:8081). A production build without the variable
// uses the address the page came from, as on the server, where Caddy serves the app and the API together.
const DEFAULT_API_URL = process.env.NODE_ENV === 'production' ? window.location.origin : 'http://localhost:8080';
export const API_URL = process.env.REACT_APP_API_URL || DEFAULT_API_URL;
export const WS_URL = process.env.REACT_APP_WS_URL || `${API_URL.replace(/^http/, 'ws')}/ws`;
