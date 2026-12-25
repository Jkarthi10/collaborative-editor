import {useState} from 'react';
import {useNavigate, useLocation, Link} from 'react-router-dom';
import {useAuth} from '../context/AuthContext';
import api from '../api/axios';

export default function Register(){
    const [username, setUsername] = useState('');
    const [email, setEmail] = useState('');
    const [password, setPassword] = useState('');
    const [error, setError] = useState('');
    const [loading, setLoading] = useState(false);

    const {login} = useAuth();
    const navigate = useNavigate();
    const location = useLocation();
    const from = location.state?.from || '/dashboard';

    const handleSubmit = async (e) => {
        e.preventDefault();
        setError('');
        setLoading(true);

        try{
            const response = await api.post('/auth/register', {username, email, password});
            const {token, username: name, email:userEmail} = response.data;

            login(token, name, userEmail);
            navigate(from, { replace: true });
        }catch(err){
            setError(err.response?.data?.message || 'Registration failed, please try again');
        }finally{
            setLoading(false);
        }
    };

    return (
        <div className="auth-page">
            <form onSubmit={handleSubmit} className="card auth-card">
                <h2>Register</h2>

                <input
                    type="text"
                    placeholder="Username"
                    value={username}
                    onChange={(e) => setUsername(e.target.value)}
                    required
                />
                <input
                    type="email"
                    placeholder="Email"
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    required
                />
                <input
                    type="password"
                    value={password}
                    placeholder="Password (min. 6 characters)"
                    onChange={(e) => setPassword(e.target.value)}
                    minLength={6}
                    required
                />

                {error && <p className="error">{error}</p>}

                <button type="submit" disabled={loading}>
                    {loading ? 'Registering...' : 'Register'}
                </button>

                <p className="muted">
                    Already have an account? <Link to="/login" state={{ from }}>Login</Link>
                </p>
            </form>
        </div>
    );
}
