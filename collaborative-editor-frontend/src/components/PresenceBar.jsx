import { useEffect, useState } from 'react';

/** Avatars of everyone currently in the document, from Yjs awareness. */
export default function PresenceBar({ awareness }) {
    const [people, setPeople] = useState([]);

    useEffect(() => {
        if (!awareness) {
            setPeople([]);
            return undefined;
        }
        const update = () => {
            const states = Array.from(awareness.getStates().entries())
                .filter(([, state]) => state.user)
                .map(([clientId, state]) => ({
                    clientId,
                    name: state.user.name,
                    color: state.user.color,
                    isSelf: clientId === awareness.clientID,
                }))
                .sort((a, b) => Number(b.isSelf) - Number(a.isSelf));
            setPeople(states);
        };
        update();
        awareness.on('change', update);
        return () => awareness.off('change', update);
    }, [awareness]);

    return (
        <div className="presence-bar" aria-label="People in this document">
            {people.map((person) => (
                <span
                    key={person.clientId}
                    className="avatar"
                    style={{ backgroundColor: person.color }}
                    title={person.isSelf ? `${person.name} (you)` : person.name}
                >
                    {initials(person.name)}
                </span>
            ))}
        </div>
    );
}

function initials(name = '?') {
    return name.split(/\s+/).filter(Boolean).slice(0, 2).map((part) => part[0].toUpperCase()).join('') || '?';
}
