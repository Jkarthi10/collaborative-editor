import {useState} from "react";
import {useNavigate, useLocation, Link} from "react-router-dom";
import {useAuth} from "../context/AuthContext";

import api from "../api/axios";

export default function Login(){
    const [email, setEmail] = useState("");
    const [password, setPassword] = useState("");
    const [error, setError] = useState("");
    const [loading, setLoading] = useState(false);

    const {login} = useAuth();
    const navigate = useNavigate();
    const location = useLocation();
    const from = location.state?.from || '/dashboard'; // e.g. a shared document link

    const handleSubmit = async (e) => {
        e.preventDefault();
        setError('');
        setLoading(true);

        try{
            const response = await api.post('/auth/login', {email, password});
            const {token, username, email:userEmail} = response.data;

            login(token, username, userEmail);
            navigate(from, { replace: true });
        }catch(err){
            setError(err.response?.data?.message || 'Login failed, please check your credentials');
        }finally{
            setLoading(false);
        }
    };

    return (
        <div className="auth-page">
            <form onSubmit={handleSubmit} className="card auth-card">
                <h2>Login</h2>

                <input
                    type="email"
                    placeholder="Email"
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    required
                />
                <input
                    type="password"
                    placeholder="Password"
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    required
                />

                {error && <p className="error">{error}</p>}

                <button type="submit" disabled={loading}>
                    {loading ? 'Logging in...' : 'Login'}
                </button>

                <p className="muted">
                    Don't have an account? <Link to="/register" state={{ from }}>Register</Link>
                </p>
            </form>
        </div>
    )
}
