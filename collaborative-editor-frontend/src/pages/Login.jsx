import {useState} from "react";
import {useNavigate, Link} from "react-router-dom";
import {useAuth} from "../context/AuthContext";

import api from "../api/axios";

export default function Login(){
    const [email, setEmail] = useState("");
    const [password, setPassword] = useState("");
    const [error, setError] = useState("");
    const [loading, setLoading] = useState(false);

    const {login} = useAuth();
    const navigate = useNavigate();

    const handleSubmit = async (e) => {
        e.preventDefault();
        setError('');
        setLoading(true);
        
        try{
            const response = await api.post('/auth/login', {email, password});
            const {token, username, email:userEmail} = response.data;

            login(token, username, userEmail);
            navigate('/dashboard');
        }catch(err){
            setError(err.response?.data?.message || 'Login failed, please check your credentials');
        }finally{
            setLoading(false);
        }
    };

    return (
        <div div style={{ maxWidth: 400, margin: '100px auto', fontFamily: 'sans-serif' }}>
            <h2>Login</h2>

            <form onSubmit={handleSubmit}>
                <div style={{ marginBottom: 12 }}>
                    <input 
                        type="email"
                        placeholder="Email"
                        value={email}
                        onChange={(e) => setEmail(e.target.value)}
                        required
                    />
                </div>

                <div style={{ marginBottom: 12 }}>
                    <input
                        type="password"
                        placeholder="Password"
                        value={password}
                        onChange={(e) => setPassword(e.target.value)}
                        required
                        />
                </div>

                {error && <p style={{color: 'red'}}> {error}</p>}

                <button type="submit" disabled = {loading} style={{ padding: 10, width: '100%' }}>
                    {loading ? 'Logging in...' : 'Login'}
                </button>
            </form>

            <p style = {{marginTop: 12}}>
                Don't have an account? <Link to="/register">Register</Link>
            </p>
        </div>
    )
}