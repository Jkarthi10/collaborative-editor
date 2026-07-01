import {useState} from 'react';
import {useNavigate, Link} from 'react-router-dom';
import {useAuth} from '../context/AuthContext';
import {api} from '../api/axios';

export default function Register(){
    const [username, setUsername] = useState('');
    const [email, setEmail] = useState('');
    const [password, setPassword] = useState('');
    const [error, setError] = useState('');
    const [loading, setLoading] = useState(false);

    const {login} = useAuth();
    const navigate = useNavigate();

    const handleSubmit = async (e) => {
        e.preventDefault();
        setError('');
        setLoading(true);

        try{
            const response = await api.post('/auth/register', {username, email, password});
            const {token, username: name, email:userEmail} = response.data;

            login(token, name, userEmail);
            navigate('/dashboard');
        }catch(err){
            setError(err.response?.data?.message || 'Registration failed, please try again');
        }finally{
            setLoading(false);
        }
    };

    return (
        <div>
            <h2>Register</h2>

            <form onSubmit={handleSubmit}>
                <div>
                    <input 
                        type="text"
                        placeholder="Username"
                        value={username}
                        onChange={(e) => setUsername(e.target.value)}
                        required
                    />
                </div>

                <div>
                    <input 
                        type = "email"
                        placeholder="Email"
                        value = {email}
                        onChange={(e) => setEmail(e.target.value)}
                        required
                        />
                </div>

                <div>
                    <input
                        type = "password"
                        value = {password}
                        placeholder="Password"
                        onChange={(e) => setPassword(e.target.value)}
                        required
                        />
                </div>

                <button type = "submit" disabled={loading}>
                    {loading ? 'Registering...' : 'Register'}
                </button>
            </form>

            <p style = {{marginTop: 12}}>
                Already have an account? <Link to="/login">Login</Link>
            </p>
        </div>
    );
}