package com.sant1sz.preguntale.whatsapp;

/**
 * Proveedor que entrega los mensajes de WhatsApp: Meta (Cloud API) o Twilio.
 * Se elige con whatsapp.proveedor; el resto del canal (números autorizados, memoria, duplicados,
 * formato y división de mensajes) es el mismo para los dos.
 */
public interface CanalWhatsApp {

    /** Nombre para los registros. */
    String nombre();

    /** Envía un mensaje de texto al número (solo dígitos, con código de país). Lanza excepción si falla. */
    void enviarTexto(String telefono, String texto);

    /** Respuestas más largas se envían en varios mensajes. */
    int maximoCaracteresPorMensaje();

    /** Marca el mensaje como leído / muestra "escribiendo…", si el proveedor lo permite. */
    default void avisarQueEstaEscribiendo(String idMensaje) {
    }
}
