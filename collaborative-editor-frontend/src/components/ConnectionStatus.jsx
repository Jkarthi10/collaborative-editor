const LABELS = {
    connecting: 'Connecting…',
    syncing: 'Syncing…',
    connected: 'Live',
    offline: 'Offline — edits will sync when you reconnect',
};

export default function ConnectionStatus({ status }) {
    return (
        <span className={`connection-status ${status}`} role="status">
            <span className="dot" />
            {LABELS[status] || status}
        </span>
    );
}
