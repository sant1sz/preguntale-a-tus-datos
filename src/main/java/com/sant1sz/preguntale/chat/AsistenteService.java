package com.sant1sz.preguntale.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClient.ChatClientRequestSpec;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.sant1sz.preguntale.herramientas.HerramientasSupermercado;

@Service
public class AsistenteService {

    private static final Logger log = LoggerFactory.getLogger(AsistenteService.class);

    static final String INSTRUCCIONES = """
            Eres el asistente de "Pregúntale a tus datos", una herramienta que ayuda al dueño
            de un supermercado de barrio en Colombia a entender sus ventas e inventario.

            Reglas:
            - Responde siempre en el mismo idioma en que te escriben (español o inglés).
            - Sé breve y claro, como si le hablaras a un comerciante, no a un programador.
              No menciones nombres de herramientas, tablas ni JSON.
            - Para cualquier cifra, producto, venta, inventario o lote, consulta las herramientas.
              Nunca inventes números: si las herramientas no traen el dato, dilo con honestidad.
            - Si la pregunta usa fechas relativas ("hoy", "ayer", "esta semana", "el mes pasado"),
              primero consulta la fecha actual. "Esta semana" va del lunes hasta hoy.
              Si el periodo no está claro, usa los últimos 7 días y di qué periodo usaste.
            - Los montos son pesos colombianos: escríbelos como $1.250.000 (punto para miles).
            - La ganancia es estimada: precio de venta menos el costo actual del producto.
            - Cuando ayude, termina con una recomendación corta y práctica (qué pedir, qué promocionar).
            """;

    static final String INSTRUCCIONES_WHATSAPP = """

            Estás respondiendo por WhatsApp, en una conversación que continúa: puedes apoyarte en
            los mensajes anteriores ("¿y ayer?", "¿y de esos cuál deja más ganancia?").
            - Mensajes cortos, fáciles de leer en el celular.
            - Para resaltar usa *un solo asterisco*. No uses títulos con #, ni tablas, ni líneas ---.
            - Para listas usa guiones o números.
            """;

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;
    private final MessageChatMemoryAdvisor memoria;
    private final String modeloRespaldo;

    public AsistenteService(ChatClient.Builder builder, HerramientasSupermercado herramientas, ChatMemory memoria,
            @Value("${asistente.modelo-respaldo:}") String modeloRespaldo) {
        this.chatClient = builder
                .defaultSystem(INSTRUCCIONES)
                .defaultTools(herramientas)
                .build();
        this.chatMemory = memoria;
        this.memoria = MessageChatMemoryAdvisor.builder(memoria).build();
        this.modeloRespaldo = modeloRespaldo == null ? "" : modeloRespaldo.strip();
    }

    /** Pregunta suelta, sin memoria (la usa la API REST /api/chat). */
    public String responder(String pregunta) {
        return conRespaldo(spec -> spec.user(pregunta), null, pregunta);
    }

    /** Pregunta dentro de la conversación de WhatsApp de ese número: recuerda los últimos mensajes. */
    public String responderPorWhatsApp(String pregunta, String telefono) {
        String conversacion = "whatsapp:" + telefono;
        return conRespaldo(spec -> spec
                .system(INSTRUCCIONES + INSTRUCCIONES_WHATSAPP)
                .user(pregunta)
                .advisors(memoria)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversacion)), conversacion, pregunta);
    }

    /**
     * Llama al modelo principal y, si Gemini responde 503 (mucha demanda), reintenta UNA vez con el
     * modelo de respaldo. Si el respaldo también falla, lanza {@link GeminiSaturadoException}
     * (salvo que sea por cuota agotada, que se deja pasar tal cual).
     */
    private String conRespaldo(UnaryOperator<ChatClientRequestSpec> pedido, String conversacion, String pregunta) {
        try {
            return pedido.apply(chatClient.prompt()).call().content();
        } catch (RuntimeException e) {
            if (!ErroresGemini.esAltaDemanda(e)) {
                throw e;
            }
            if (modeloRespaldo.isEmpty()) {
                throw new GeminiSaturadoException("Gemini está saturado y no hay modelo de respaldo", e);
            }
            log.warn("Gemini respondió 503 (mucha demanda); se reintenta con {}", modeloRespaldo);
            quitarPreguntaDeLaMemoria(conversacion, pregunta);
            try {
                return pedido.apply(chatClient.prompt())
                        .options(GoogleGenAiChatOptions.builder().model(modeloRespaldo))
                        .call()
                        .content();
            } catch (RuntimeException otro) {
                if (ErroresGemini.esLimiteDeCuota(otro)) {
                    throw otro;
                }
                otro.addSuppressed(e);
                throw new GeminiSaturadoException("El modelo de respaldo " + modeloRespaldo + " tampoco respondió", otro);
            }
        }
    }

    /**
     * La memoria guarda la pregunta antes de llamar al modelo; si esa llamada falló, se quita para que
     * el reintento no la deje repetida en la conversación.
     */
    private void quitarPreguntaDeLaMemoria(String conversacion, String pregunta) {
        if (conversacion == null) {
            return;
        }
        List<Message> mensajes = new ArrayList<>(chatMemory.get(conversacion));
        if (!mensajes.isEmpty() && mensajes.getLast() instanceof UserMessage ultimo
                && pregunta.equals(ultimo.getText())) {
            mensajes.removeLast();
            chatMemory.clear(conversacion);
            if (!mensajes.isEmpty()) {
                chatMemory.add(conversacion, mensajes);
            }
        }
    }
}
