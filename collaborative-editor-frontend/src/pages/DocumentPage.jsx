import { useEffect, useReducer, useRef, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import * as Y from 'yjs';
import Quill from 'quill';
import QuillCursors from 'quill-cursors';
import { QuillBinding } from 'y-quill';
import { IndexeddbPersistence } from 'y-indexeddb';
import 'quill/dist/quill.snow.css';

import api from '../api/axios';
import { WS_URL } from '../config';
import { useAuth } from '../context/AuthContext';
import { StompYjsProvider } from '../collab/StompYjsProvider';
import { TEXT_NAME } from '../collab/versions';
import { colorFor } from '../collab/colors';
import PresenceBar from '../components/PresenceBar';
import ConnectionStatus from '../components/ConnectionStatus';
import VersionHistory from '../components/VersionHistory';

Quill.register('modules/cursors', QuillCursors);

const TOOLBAR = [
    [{ header: [1, 2, 3, false] }],
    ['bold', 'italic', 'underline', 'strike'],
    [{ list: 'ordered' }, { list: 'bullet' }],
    ['blockquote', 'code-block', 'link'],
    ['clean'],
];

export default function DocumentPage() {
    const { documentId } = useParams();
    const { user } = useAuth();
    const editorRef = useRef(null);

    const [documentInfo, setDocumentInfo] = useState(null);
    const [error, setError] = useState('');
    const [status, setStatus] = useState('connecting');
    const [session, setSession] = useState(null); // { doc, provider }
    const [showHistory, setShowHistory] = useState(false);
    const [versionsKey, refreshVersions] = useReducer((n) => n + 1, 0);
    const [copied, setCopied] = useState(false);

    // Opening the document also makes us a collaborator (link sharing)
    useEffect(() => {
        setDocumentInfo(null);
        setError('');
        api.get(`/documents/${documentId}`)
            .then((response) => setDocumentInfo(response.data))
            .catch((err) => setError(err.response?.data?.message || 'Could not open this document'));
    }, [documentId]);

    const ready = documentInfo?.id === documentId;

    useEffect(() => {
        if (!ready) return undefined;

        const doc = new Y.Doc();
        const container = editorRef.current;
        const editorElement = document.createElement('div');
        container.appendChild(editorElement);

        const quill = new Quill(editorElement, {
            theme: 'snow',
            placeholder: 'Start writing…',
            modules: {
                cursors: true,
                toolbar: TOOLBAR,
                history: { userOnly: true }, // undo only your own changes
            },
        });

        // Local copy: edits survive a refresh or closing the tab while offline
        const persistence = new IndexeddbPersistence(`collab-doc-${documentId}`, doc);

        const provider = new StompYjsProvider({
            documentId,
            doc,
            wsUrl: WS_URL,
            token: localStorage.getItem('token'),
            http: api,
            onStatusChange: setStatus,
            onVersionsChanged: refreshVersions,
        });
        provider.awareness.setLocalStateField('user', {
            name: user.username,
            color: colorFor(user.email),
        });

        const binding = new QuillBinding(doc.getText(TEXT_NAME), quill, provider.awareness);

        // Load the local copy first so offline edits are part of the first sync
        let cancelled = false;
        Promise.race([persistence.whenSynced, new Promise((resolve) => setTimeout(resolve, 1500))])
            .then(() => {
                if (!cancelled) provider.connect();
            });

        setSession({ doc, provider });

        return () => {
            cancelled = true;
            setSession(null);
            binding.destroy();
            provider.destroy();
            persistence.destroy();
            doc.destroy();
            container.innerHTML = '';
        };
    }, [ready, documentId, user.username, user.email]);

    const copyLink = async () => {
        await navigator.clipboard.writeText(window.location.href);
        setCopied(true);
        setTimeout(() => setCopied(false), 2000);
    };

    if (error) {
        return (
            <div className="page centered">
                <p className="error">{error}</p>
                <Link to="/dashboard">Back to your documents</Link>
            </div>
        );
    }

    return (
        <div className="document-page">
            <header className="document-header">
                <div className="document-title">
                    <Link to="/dashboard" className="back-link" title="Your documents">&larr;</Link>
                    <h1>{documentInfo?.title || 'Loading…'}</h1>
                    <ConnectionStatus status={status} />
                </div>
                <div className="document-actions">
                    <PresenceBar awareness={session?.provider.awareness} />
                    <button className="secondary" onClick={copyLink}>{copied ? 'Link copied' : 'Share link'}</button>
                    <button className="secondary" onClick={() => setShowHistory((open) => !open)}>
                        {showHistory ? 'Close history' : 'Version history'}
                    </button>
                </div>
            </header>

            <div className="document-body">
                <div className="editor-shell" ref={editorRef} />
                {showHistory && session && (
                    <VersionHistory
                        documentId={documentId}
                        doc={session.doc}
                        provider={session.provider}
                        online={status === 'connected'}
                        refreshKey={versionsKey}
                        onClose={() => setShowHistory(false)}
                    />
                )}
            </div>
        </div>
    );
}
