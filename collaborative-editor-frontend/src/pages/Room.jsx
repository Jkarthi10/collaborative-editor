

export default function Room(){

    const {roomId} = useParams();
    return (
        <div style={{ padding: 40, fontFamily: 'sans-serif' }}>
            <h2>Room ID: {roomId}</h2>
            <p> Editor</p>
        </div>
    );
}