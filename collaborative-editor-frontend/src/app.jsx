import {BrowserRouter, Routes, Route, Navigate} from 'react-router-dom';
import {AuthProvider} from './context/AuthContext';
import ProtectedRoute from './context/ProtectedRoute';

import Login from './pages/Login';
import Register from './pages/Register';
import Dashboard from './pages/Dashboard';
import Room from './pages/Room';

export default function App(){
    return (
        <AuthProvider>
            <BrowserRouter>
            <Routes>
                <Route path="/login" element={<Login />} />
                <Route path="/register" element={<Register />} />

                <Route path="/dashboard" 
                    element={
                        <ProtectedRoute>
                            <Dashboard />
                        </ProtectedRoute>
                    } />

                <Route path = "/rooms"
                    element={
                        <ProtectedRoute>
                            <Room/>
                        </ProtectedRoute>
                    }
                    />
                <Route path="*" element={<Navigate to="/login" replace />} />
            </Routes>
            </BrowserRouter>
        </AuthProvider>
    )
}