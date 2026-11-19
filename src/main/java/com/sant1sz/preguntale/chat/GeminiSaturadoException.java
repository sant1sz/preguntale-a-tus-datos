package com.sant1sz.preguntale.chat;

/** Gemini respondió 503 (mucha demanda) y el modelo de respaldo tampoco pudo responder. */
public class GeminiSaturadoException extends RuntimeException {

    public GeminiSaturadoException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
