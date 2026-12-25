import { Navigate, useLocation } from "react-router-dom";
import {useAuth} from "./AuthContext";

export default function ProtectedRoute({children}){
    const {user} = useAuth();
    const location = useLocation();

    if(!user){
        // Remember where we were going, so a shared document link still works after login
        return <Navigate to="/login" replace state={{ from: location.pathname }} />;
    }

    return children;
}
