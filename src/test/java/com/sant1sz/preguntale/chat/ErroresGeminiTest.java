package com.sant1sz.preguntale.chat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.google.genai.errors.ClientException;
import com.google.genai.errors.ServerException;

class ErroresGeminiTest {

    @Test
    void reconoceUn503AunqueVengaEnvuelto() {
        var error = new RuntimeException("Failed to generate content",
                new ServerException(503, "UNAVAILABLE", "This model is currently experiencing high demand."));
        assertTrue(ErroresGemini.esAltaDemanda(error));
        assertFalse(ErroresGemini.esLimiteDeCuota(error));
    }

    @Test
    void reconoceUn429DeCuota() {
        var error = new RuntimeException("Failed", new ClientException(429, "RESOURCE_EXHAUSTED", "quota"));
        assertTrue(ErroresGemini.esLimiteDeCuota(error));
        assertFalse(ErroresGemini.esAltaDemanda(error));
    }

    @Test
    void otrosErroresNoSonNiCuotaNiDemanda() {
        var error = new RuntimeException("Failed", new ServerException(500, "INTERNAL", "Internal error"));
        assertFalse(ErroresGemini.esAltaDemanda(error));
        assertFalse(ErroresGemini.esLimiteDeCuota(error));
        assertFalse(ErroresGemini.esAltaDemanda(new IllegalStateException("El arroz cuesta $5030")));
    }
}
