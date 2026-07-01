import {useNavigate} from 'react-router-dom';
import {useState} from 'react';
import {useAuth} from '../context/AuthContext';
import api from '../api/axios';

export default function Dashboard(){
    const [roomName, setRoomName] = useState('');
    const [error, setError] = useState('');
    const [loading, setLoading] = useState(false);

    const {user, logout} = useAuth();
    const navigate = useNavigate();

    const handleCreateRoom = async (e) => {
        e.preventDefault();

        setError('');

        try{
            const response = await api.post('/rooms', {name: roomName});
            const { roomCode } = response.data;
            navigate(`/room/${roomCode}`);
        } catch (err){
            setError('Failed to create room');
        }finally{
            setLoading(false);
        }
    };

    const handleLogout = () => {
        logout();
        navigate('/login');
    }

    return (
        <div>
            <div>
                <h2>Welcome, {user?.username}</h2>
                <button onClick={handleLogout}>Logout</button>
            </div>

            <hr />

            <h3>Create a new room</h3>
            <form onSubmit={handleCreateRoom}>
                <input
                    type="text"
                    value={roomName}
                    onChange={(e) => setRoomName(e.target.value)}
                    placeholder="Room Name"
                    required
                />
                {error && <p style={{color: 'red'}}>{error}</p>}

                <button type="submit" disabled={loading}>
                    {loading ? 'Creating...' : 'Create Room'}
                </button>
            </form>
            {error && <p>{error}</p>}
        </div>
    )
}