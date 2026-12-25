import {useNavigate} from 'react-router-dom';
import {useEffect, useState} from 'react';
import {useAuth} from '../context/AuthContext';
import api from '../api/axios';

export default function Dashboard(){
    const [documents, setDocuments] = useState([]);
    const [title, setTitle] = useState('');
    const [link, setLink] = useState('');
    const [error, setError] = useState('');
    const [loading, setLoading] = useState(false);

    const {user, logout} = useAuth();
    const navigate = useNavigate();

    useEffect(() => {
        api.get('/documents')
            .then((response) => setDocuments(response.data))
            .catch(() => setError('Could not load your documents'));
    }, []);

    const handleCreate = async (e) => {
        e.preventDefault();
        setError('');
        setLoading(true);

        try{
            const response = await api.post('/documents', {title});
            navigate(`/documents/${response.data.id}`);
        } catch (err){
            setError(err.response?.data?.message || 'Failed to create document');
        }finally{
            setLoading(false);
        }
    };

    // Accepts a full shared link or just the document id
    const handleOpenLink = (e) => {
        e.preventDefault();
        const match = link.match(/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i);
        if (!match) {
            setError('That does not look like a document link');
            return;
        }
        navigate(`/documents/${match[0]}`);
    };

    const handleLogout = () => {
        logout();
        navigate('/login');
    };

    return (
        <div className="page">
            <header className="page-header">
                <h2>Welcome, {user?.username}</h2>
                <button className="secondary" onClick={handleLogout}>Logout</button>
            </header>

            <section className="card">
                <h3>New document</h3>
                <form onSubmit={handleCreate} className="inline-form">
                    <input
                        type="text"
                        value={title}
                        onChange={(e) => setTitle(e.target.value)}
                        placeholder="Untitled document"
                        maxLength={200}
                    />
                    <button type="submit" disabled={loading}>
                        {loading ? 'Creating...' : 'Create'}
                    </button>
                </form>

                <h3>Open a shared link</h3>
                <form onSubmit={handleOpenLink} className="inline-form">
                    <input
                        type="text"
                        value={link}
                        onChange={(e) => setLink(e.target.value)}
                        placeholder="Paste a document link"
                        required
                    />
                    <button type="submit" className="secondary">Open</button>
                </form>
                {error && <p className="error">{error}</p>}
            </section>

            <section className="card">
                <h3>Your documents</h3>
                {documents.length === 0 ? (
                    <p className="muted">No documents yet. Create one, or open a link someone shared with you.</p>
                ) : (
                    <ul className="document-list">
                        {documents.map((doc) => (
                            <li key={doc.id}>
                                <button className="document-item" onClick={() => navigate(`/documents/${doc.id}`)}>
                                    <span className="document-name">{doc.title}</span>
                                    <span className="muted">
                                        {doc.role === 'OWNER' ? 'Owner' : `Shared by ${doc.ownerEmail}`}
                                        {' · edited '}{new Date(doc.updatedAt).toLocaleString()}
                                    </span>
                                </button>
                            </li>
                        ))}
                    </ul>
                )}
            </section>
        </div>
    )
}
