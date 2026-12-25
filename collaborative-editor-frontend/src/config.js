// Point the app at another backend instance with e.g. REACT_APP_API_URL=http://localhost:8081
export const API_URL = process.env.REACT_APP_API_URL || 'http://localhost:8080';
export const WS_URL = process.env.REACT_APP_WS_URL || `${API_URL.replace(/^http/, 'ws')}/ws`;
