package com.sant1sz.preguntale.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;

import com.google.genai.errors.ClientException;
import com.google.genai.errors.ServerException;
import com.sant1sz.preguntale.herramientas.HerramientasSupermercado;

class AsistenteServiceTest {

    private static final String PRINCIPAL = "gemini-3.5-flash";
    private static final String RESPALDO = "gemini-3.1-flash-lite";
    private static final String CONVERSACION = "whatsapp:573001234567";

    private final ModeloFalso modelo = new ModeloFalso();
    private final ChatMemory memoria = MessageWindowChatMemory.builder()
            .chatMemoryRepository(new InMemoryChatMemoryRepository()).maxMessages(10).build();

    @Test
    void sinErroresUsaSoloElModeloPrincipal() {
        modelo.respuestas("Vendiste $1.294.400");

        assertEquals("Vendiste $1.294.400", asistente(RESPALDO).responder("¿Cuánto vendí hoy?"));
        assertEquals(List.of(PRINCIPAL), modelo.modelosUsados());
    }

    @Test
    void siGeminiEstaSaturadoReintentaUnaVezConElModeloDeRespaldo() {
        modelo.respuestas(saturado(), "Vendiste $1.294.400");

        assertEquals("Vendiste $1.294.400", asistente(RESPALDO).responder("¿Cuánto vendí hoy?"));
        assertEquals(List.of(PRINCIPAL, RESPALDO), modelo.modelosUsados());
    }

    @Test
    void siElRespaldoTambienFallaAvisaQueHayMuchaDemanda() {
        modelo.respuestas(saturado(), saturado());

        var error = assertThrows(GeminiSaturadoException.class, () -> asistente(RESPALDO).responder("Hola"));
        assertEquals(List.of(PRINCIPAL, RESPALDO), modelo.modelosUsados());
        assertEquals(1, error.getCause().getSuppressed().length, "conserva el 503 original para el registro");
    }

    @Test
    void sinModeloDeRespaldoConfiguradoNoReintenta() {
        modelo.respuestas(saturado());

        assertThrows(GeminiSaturadoException.class, () -> asistente("  ").responder("Hola"));
        assertEquals(List.of(PRINCIPAL), modelo.modelosUsados());
    }

    @Test
    void losDemasErroresNoUsanElRespaldo() {
        RuntimeException cuota = envuelto(new ClientException(429, "RESOURCE_EXHAUSTED", "You exceeded your current quota"));
        modelo.respuestas(cuota);

        assertSame(cuota, assertThrows(RuntimeException.class, () -> asistente(RESPALDO).responder("Hola")));
        assertEquals(List.of(PRINCIPAL), modelo.modelosUsados());
    }

    @Test
    void siElRespaldoSeQuedaSinCuotaSeInformaLaCuota() {
        modelo.respuestas(saturado(), envuelto(new ClientException(429, "RESOURCE_EXHAUSTED", "quota")));

        var error = assertThrows(RuntimeException.class, () -> asistente(RESPALDO).responder("Hola"));
        assertTrue(ErroresGemini.esLimiteDeCuota(error));
    }

    @Test
    void porWhatsAppElReintentoNoDejaLaPreguntaRepetidaEnLaMemoria() {
        modelo.respuestas(saturado(), "Vendiste $1.294.400");

        asistente(RESPALDO).responderPorWhatsApp("¿Cuánto vendí hoy?", "573001234567");

        List<Message> conversacion = memoria.get(CONVERSACION);
        assertEquals(List.of(MessageType.USER, MessageType.ASSISTANT),
                conversacion.stream().map(Message::getMessageType).toList());
        assertEquals("¿Cuánto vendí hoy?", conversacion.getFirst().getText());
        assertEquals(List.of(PRINCIPAL, RESPALDO), modelo.modelosUsados());
    }

    @Test
    void elRespaldoRecibeElHistorialDeLaConversacion() {
        var asistente = asistente(RESPALDO);
        modelo.respuestas("Hoy vendiste $1.294.400", saturado(), "Ayer vendiste $980.000");

        asistente.responderPorWhatsApp("¿Cuánto vendí hoy?", "573001234567");
        asistente.responderPorWhatsApp("¿Y ayer?", "573001234567");

        List<String> textosAlRespaldo = modelo.prompts.getLast().getInstructions().stream()
                .filter(m -> m.getMessageType() != MessageType.SYSTEM).map(Message::getText).toList();
        assertEquals(List.of("¿Cuánto vendí hoy?", "Hoy vendiste $1.294.400", "¿Y ayer?"), textosAlRespaldo);
        assertEquals(4, memoria.get(CONVERSACION).size());
    }

    private AsistenteService asistente(String respaldo) {
        var herramientas = new HerramientasSupermercado(null, Clock.systemDefaultZone());
        return new AsistenteService(ChatClient.builder(modelo), herramientas, memoria, respaldo);
    }

    /** Así llega un 503 real: la excepción del SDK de Google envuelta por Spring AI. */
    private static RuntimeException saturado() {
        return envuelto(new ServerException(503, "UNAVAILABLE",
                "This model is currently experiencing high demand. Please try again later."));
    }

    private static RuntimeException envuelto(Exception causa) {
        return new RuntimeException("Failed to generate content", causa);
    }

    /** Modelo de chat falso: entrega respuestas o errores en orden y anota cada prompt que recibe. */
    private static class ModeloFalso implements ChatModel {

        private final Deque<Object> pendientes = new ArrayDeque<>();
        final List<Prompt> prompts = new ArrayList<>();

        void respuestas(Object... respuestas) {
            pendientes.addAll(List.of(respuestas));
        }

        List<String> modelosUsados() {
            return prompts.stream().map(p -> p.getOptions() == null || p.getOptions().getModel() == null
                    ? PRINCIPAL : p.getOptions().getModel()).toList();
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            prompts.add(prompt);
            Object siguiente = pendientes.removeFirst();
            if (siguiente instanceof RuntimeException error) {
                throw error;
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage((String) siguiente))));
        }

        @Override
        public ChatOptions getDefaultOptions() {
            return GoogleGenAiChatOptions.builder().model(PRINCIPAL).build();
        }
    }
}
