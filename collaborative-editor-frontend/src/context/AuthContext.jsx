import { createContext, useContext, useState } from 'react';

const AuthContext = createContext(null);

export function AuthProvider({ children }){
    const [user, setUser] = useState(() => {
        const saved = localStorage.getItem('user');
        return saved ? JSON.parse(saved) : null;
    });

    const login = (token, username, email) => {
        localStorage.setItem('token', token);
        localStorage.setItem('user', JSON.stringify({ username, email }));
        setUser({ username, email });
    };

    const logout = () => {
        localStorage.removeItem('token');
        localStorage.removeItem('user');
        setUser(null);
        clearOfflineCopies();
    };

    return (
        <AuthContext.Provider value={{ user, login, logout }}>
            {children}
        </AuthContext.Provider>
    );
}

export function useAuth() {
    return useContext(AuthContext);
}

// Documents are cached in IndexedDB for offline editing; don't leave them behind for the next user
async function clearOfflineCopies() {
    if (!window.indexedDB?.databases) return;
    const databases = await window.indexedDB.databases();
    databases
        .filter((db) => db.name?.startsWith('collab-doc-'))
        .forEach((db) => window.indexedDB.deleteDatabase(db.name));
}
