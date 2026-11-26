package com.sant1sz.preguntale.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.twilio.exception.ApiException;
import com.twilio.http.HttpClient;
import com.twilio.http.HttpMethod;
import com.twilio.http.Request;
import com.twilio.http.Response;

class ClienteTwilioTest {

    private static final String SID = "AC00000000000000000000000000000000";

    @Test
    void enviaElMensajeConLaApiRestDeMensajes() {
        var http = new HttpFalso(201, "{\"sid\":\"SM1\",\"status\":\"queued\"}");
        var cliente = new ClienteTwilio(propiedades(), http);

        cliente.enviarTexto("573001234567", "*Total:* $1.294.400");

        assertEquals(1, http.peticiones.size());
        Request peticion = http.peticiones.getFirst();
        assertEquals(HttpMethod.POST, peticion.getMethod());
        assertEquals("https://api.twilio.com/2010-04-01/Accounts/" + SID + "/Messages.json",
                peticion.constructURL().toString());
        assertEquals(SID, peticion.getUsername());

        Map<String, String> formulario = formulario(peticion);
        assertEquals("whatsapp:+573001234567", formulario.get("To"));
        assertEquals("whatsapp:+17372212163", formulario.get("From"));
        assertEquals("*Total:* $1.294.400", formulario.get("Body"));
        assertFalse(peticion.encodeFormBody().contains("token-secreto"), "el Auth Token no va en el cuerpo");
    }

    @Test
    void siTwilioRechazaElMensajeLanzaUnaExcepcion() {
        var http = new HttpFalso(400, "{\"code\":63015,\"message\":\"Recipient has not joined the sandbox\",\"status\":400}");
        var cliente = new ClienteTwilio(propiedades(), http);

        assertThrows(ApiException.class, () -> cliente.enviarTexto("573001234567", "Hola"));
    }

    @Test
    void usaElLimiteDeCaracteresDeTwilio() {
        assertEquals(1600, new ClienteTwilio(propiedades(), new HttpFalso(201, "{}")).maximoCaracteresPorMensaje());
    }

    @Test
    void convierteLosNumerosAlFormatoDeWhatsAppDeTwilio() {
        assertEquals("whatsapp:+17372212163", ClienteTwilio.direccion("+1 737 221 2163"));
        assertEquals("whatsapp:+573001234567", ClienteTwilio.direccion("573001234567"));
    }

    private static TwilioPropiedades propiedades() {
        return new TwilioPropiedades(SID, "token-secreto", "+17372212163",
                "https://ejemplo.trycloudflare.com/webhook/twilio", 1600);
    }

    private static Map<String, String> formulario(Request peticion) {
        Map<String, String> campos = new LinkedHashMap<>();
        for (String par : peticion.encodeFormBody().split("&")) {
            String[] partes = par.split("=", 2);
            campos.put(URLDecoder.decode(partes[0], StandardCharsets.UTF_8),
                    URLDecoder.decode(partes.length > 1 ? partes[1] : "", StandardCharsets.UTF_8));
        }
        return campos;
    }

    /** Cliente HTTP falso: guarda las peticiones y responde siempre lo mismo, sin salir a internet. */
    private static class HttpFalso extends HttpClient {

        final List<Request> peticiones = new ArrayList<>();
        private final int codigo;
        private final String cuerpo;

        HttpFalso(int codigo, String cuerpo) {
            this.codigo = codigo;
            this.cuerpo = cuerpo;
        }

        @Override
        public Response makeRequest(Request peticion) {
            peticiones.add(peticion);
            return new Response(cuerpo, codigo);
        }
    }
}
