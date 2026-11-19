package com.sant1sz.preguntale.chat;

import com.google.genai.errors.ApiException;

/** Reconoce en la cadena de causas los errores de Gemini que merecen un trato especial. */
public final class ErroresGemini {

    private ErroresGemini() {
    }

    /** 503: el modelo está saturado ("high demand"). Suele pasar en picos y dura poco. */
    public static boolean esAltaDemanda(Throwable error) {
        return tieneCodigo(error, 503, "UNAVAILABLE");
    }

    /** 429: se agotó la cuota gratuita (por minuto o por día). */
    public static boolean esLimiteDeCuota(Throwable error) {
        return tieneCodigo(error, 429, "RESOURCE_EXHAUSTED");
    }

    private static boolean tieneCodigo(Throwable error, int codigo, String estado) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof ApiException api && api.code() == codigo) {
                return true;
            }
            String mensaje = t.getMessage();
            if (mensaje != null && (mensaje.startsWith(codigo + " ") || mensaje.contains(estado))) {
                return true;
            }
        }
        return false;
    }
}
