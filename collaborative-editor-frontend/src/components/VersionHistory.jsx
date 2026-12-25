import { useEffect, useRef, useState } from 'react';
import Quill from 'quill';
import api from '../api/axios';
import { loadVersionDelta, replaceContent } from '../collab/versions';

export default function VersionHistory({ documentId, doc, provider, online, refreshKey, onClose }) {
    const [versions, setVersions] = useState([]);
    const [error, setError] = useState('');
    const [label, setLabel] = useState('');
    const [saving, setSaving] = useState(false);
    const [preview, setPreview] = useState(null); // { version, delta }

    useEffect(() => {
        api.get(`/documents/${documentId}/versions`)
            .then((response) => setVersions(response.data))
            .catch(() => setError('Could not load versions'));
    }, [documentId, refreshKey]);

    const saveVersion = async (e) => {
        e.preventDefault();
        setSaving(true);
        setError('');
        try {
            await provider.createSnapshot('MANUAL', label || 'Named version');
            setLabel('');
        } catch {
            setError('Could not save version');
        } finally {
            setSaving(false);
        }
    };

    const openPreview = async (versionId) => {
        setError('');
        try {
            setPreview(await loadVersionDelta(api, documentId, versionId));
        } catch {
            setError('Could not load that version');
        }
    };

    const restore = async () => {
        const name = describe(preview.version);
        if (!window.confirm(`Replace the current content with "${name}" for everyone?`)) return;
        try {
            // Keep the current state as a version, so the restore can itself be undone
            await provider.createSnapshot('MANUAL', `Before restoring "${name}"`);
            replaceContent(doc, preview.delta);
            setPreview(null);
        } catch {
            setError('Restore failed');
        }
    };

    return (
        <aside className="version-panel">
            <div className="version-panel-header">
                <h2>Version history</h2>
                <button className="link-button" onClick={onClose} aria-label="Close">&times;</button>
            </div>

            <form onSubmit={saveVersion} className="save-version">
                <input
                    value={label}
                    onChange={(e) => setLabel(e.target.value)}
                    placeholder="Name this version"
                    maxLength={100}
                />
                <button type="submit" disabled={saving || !online}>{saving ? 'Saving…' : 'Save'}</button>
            </form>

            {error && <p className="error">{error}</p>}

            <ul className="version-list">
                {versions.map((version) => (
                    <li key={version.id}>
                        <button className="version-item" onClick={() => openPreview(version.id)}>
                            <span className="version-label">{describe(version)}</span>
                            <span className="version-meta">
                                {new Date(version.createdAt).toLocaleString()} · {version.createdByEmail}
                            </span>
                        </button>
                    </li>
                ))}
                {versions.length === 0 && <li className="muted">No versions yet. They are saved automatically as you edit.</li>}
            </ul>

            {preview && (
                <div className="modal-backdrop" onClick={() => setPreview(null)}>
                    <div className="modal" onClick={(e) => e.stopPropagation()}>
                        <div className="modal-header">
                            <h3>{describe(preview.version)}</h3>
                            <span className="muted">{new Date(preview.version.createdAt).toLocaleString()}</span>
                        </div>
                        <VersionPreview delta={preview.delta} />
                        <div className="modal-actions">
                            <button className="secondary" onClick={() => setPreview(null)}>Close</button>
                            <button onClick={restore} disabled={!online} title={online ? '' : 'Reconnect to restore'}>
                                Restore this version
                            </button>
                        </div>
                    </div>
                </div>
            )}
        </aside>
    );
}

function VersionPreview({ delta }) {
    const ref = useRef(null);

    useEffect(() => {
        const container = ref.current;
        const element = document.createElement('div');
        container.appendChild(element);
        const quill = new Quill(element, { theme: 'snow', readOnly: true, modules: { toolbar: false } });
        quill.setContents(delta);
        return () => {
            container.innerHTML = '';
        };
    }, [delta]);

    return <div className="version-preview" ref={ref} />;
}

function describe(version) {
    return version.kind === 'AUTO' ? 'Autosave' : version.label;
}
