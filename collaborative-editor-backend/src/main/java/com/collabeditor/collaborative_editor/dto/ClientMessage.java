package com.collabeditor.collaborative_editor.dto;

/**
 * Payload a browser sends over STOMP.
 *
 * @param origin random id of the sending editor tab, echoed back so it can recognise its own messages
 * @param data   Yjs update or y-protocols awareness update (base64 in JSON)
 * @param query  awareness only: ask everyone else to re-send their presence
 */
public record ClientMessage(String origin, byte[] data, Boolean query) {
}
