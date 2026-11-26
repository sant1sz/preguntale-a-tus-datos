package com.sant1sz.preguntale.whatsapp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.sant1sz.preguntale.whatsapp.NotificacionWhatsApp.MensajeEntrante;
import com.twilio.security.RequestValidator;

class TwilioWebhookControllerTest {

    private static final String TOKEN = "token-de-prueba-twilio";
    private static final String URL_PUBLICA = "https://ejemplo.trycloudflare.com/webhook/twilio";
    /**
     * Firma de {@link #mensaje()} con TOKEN y URL_PUBLICA, calculada aparte en Python siguiendo el algoritmo
     * publicado por Twilio: base64(HMAC-SHA1(token, url + cada parámetro ordenado como nombre+valor)).
     */
    private static final String FIRMA_CONOCIDA = "cOFUK2Fyk8tJXsUuxLHTiTIjaLI=";

    private ProcesadorMensajes procesador;
    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        procesador = mock(ProcesadorMensajes.class);
        var controlador = new TwilioWebhookController(propiedades(URL_PUBLICA), new RegistroMensajes(), procesador);
        mvc = MockMvcBuilders.standaloneSetup(controlador).build();
    }

    // --- Firma (RequestValidator del SDK oficial) ---

    @Test
    void elValidadorDelSdkReproduceElEjemploDeLaDocumentacionDeTwilio() {
        Map<String, String> parametros = new LinkedHashMap<>();
        parametros.put("CallSid", "CA1234567890ABCDE");
        parametros.put("Caller", "+12349013030");
        parametros.put("Digits", "1234");
        parametros.put("From", "+12349013030");
        parametros.put("To", "+18005551212");
        var validador = new RequestValidator("12345");

        assertTrue(validador.validate("https://mycompany.com/myapp.php?foo=1&bar=2", parametros,
                "0/KCTR6DLpKmkAf8muzZqo1nDgQ="));
        assertFalse(validador.validate("https://mycompany.com/myapp.php?foo=1&bar=2", parametros,
                "0/KCTR6DLpKmkAf8muzZqo1nDgQ"));
    }

    @Test
    void laFirmaConocidaDeUnMensajeDeWhatsAppEsValida() {
        var validador = new RequestValidator(TOKEN);
        assertTrue(validador.validate(URL_PUBLICA, mensaje(), FIRMA_CONOCIDA));

        Map<String, String> alterado = new LinkedHashMap<>(mensaje());
        alterado.put("Body", "¿Cuánto vendí ayer?");
        assertFalse(validador.validate(URL_PUBLICA, alterado, FIRMA_CONOCIDA));
        assertFalse(new RequestValidator("otro-token").validate(URL_PUBLICA, mensaje(), FIRMA_CONOCIDA));
    }

    // --- Webhook ---

    @Test
    void conFirmaValidaRespondeTwimlVacioYEncolaElMensaje() throws Exception {
        mvc.perform(aviso(mensaje(), FIRMA_CONOCIDA))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_XML))
                .andExpect(content().string(TwilioWebhookController.TWIML_VACIO));

        ArgumentCaptor<MensajeEntrante> capturado = ArgumentCaptor.forClass(MensajeEntrante.class);
        verify(procesador).encolar(capturado.capture());
        var m = capturado.getValue();
        assertEquals("SM0123456789abcdef0123456789abcdef", m.id());
        assertEquals("whatsapp:+573001234567", m.telefono());
        assertEquals("¿Cuánto vendí hoy?", m.texto());
        assertTrue(m.esTexto());
    }

    @Test
    void conFirmaInvalidaOAusenteResponde403YNoProcesaNada() throws Exception {
        mvc.perform(aviso(mensaje(), "firma-falsa=")).andExpect(status().isForbidden());
        mvc.perform(aviso(mensaje(), null)).andExpect(status().isForbidden());
        verifyNoInteractions(procesador);
    }

    @Test
    void laFirmaSeValidaConLaUrlPublicaYNoConLaQueVeSpring() throws Exception {
        // Si se configurara la URL local, la firma que Twilio calculó con la URL del túnel no coincidiría
        var conUrlLocal = new TwilioWebhookController(propiedades("http://localhost:8080/webhook/twilio"),
                new RegistroMensajes(), procesador);
        MockMvcBuilders.standaloneSetup(conUrlLocal).build()
                .perform(aviso(mensaje(), FIRMA_CONOCIDA))
                .andExpect(status().isForbidden());
        verifyNoInteractions(procesador);
    }

    @Test
    void ignoraLosMensajesRepetidosPorMessageSid() throws Exception {
        mvc.perform(aviso(mensaje(), FIRMA_CONOCIDA)).andExpect(status().isOk());
        mvc.perform(aviso(mensaje(), FIRMA_CONOCIDA))
                .andExpect(status().isOk())
                .andExpect(content().string(TwilioWebhookController.TWIML_VACIO));
        verify(procesador, times(1)).encolar(any());
    }

    @Test
    void unaFotoSinTextoLlegaComoMensajeQueNoEsTexto() throws Exception {
        Map<String, String> foto = new LinkedHashMap<>(mensaje());
        foto.put("Body", "");
        foto.put("NumMedia", "1");
        foto.put("MediaContentType0", "image/jpeg");
        foto.put("MessageSid", "MM0123456789abcdef0123456789abcdef");
        String firma = firmar(foto);

        mvc.perform(aviso(foto, firma)).andExpect(status().isOk());

        ArgumentCaptor<MensajeEntrante> capturado = ArgumentCaptor.forClass(MensajeEntrante.class);
        verify(procesador).encolar(capturado.capture());
        assertEquals("media", capturado.getValue().tipo());
        assertFalse(capturado.getValue().esTexto());
    }

    @Test
    void noArrancaSinLasCredencialesDeTwilio() {
        var incompletas = new TwilioPropiedades(null, " ", "+17372212163", null, 1600);
        var error = assertThrows(IllegalStateException.class,
                () -> new TwilioWebhookController(incompletas, new RegistroMensajes(), procesador));
        assertTrue(error.getMessage().contains("twilio.account-sid"));
        assertTrue(error.getMessage().contains("twilio.auth-token"));
        assertTrue(error.getMessage().contains("twilio.url-publica-webhook"));
    }

    /** Formulario que envía Twilio cuando llega un WhatsApp al entorno de prueba (valores de ejemplo). */
    private static Map<String, String> mensaje() {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("SmsMessageSid", "SM0123456789abcdef0123456789abcdef");
        p.put("NumMedia", "0");
        p.put("ProfileName", "Santiago");
        p.put("MessageType", "text");
        p.put("WaId", "573001234567");
        p.put("Body", "¿Cuánto vendí hoy?");
        p.put("To", "whatsapp:+17372212163");
        p.put("NumSegments", "1");
        p.put("MessageSid", "SM0123456789abcdef0123456789abcdef");
        p.put("AccountSid", "AC00000000000000000000000000000000");
        p.put("From", "whatsapp:+573001234567");
        p.put("ApiVersion", "2010-04-01");
        return p;
    }

    private static MockHttpServletRequestBuilder aviso(Map<String, String> parametros, String firma) {
        var peticion = post("/webhook/twilio").contentType(MediaType.APPLICATION_FORM_URLENCODED);
        parametros.forEach(peticion::param);
        if (firma != null) {
            peticion.header("X-Twilio-Signature", firma);
        }
        return peticion;
    }

    /** Para casos adicionales; la firma de referencia independiente es FIRMA_CONOCIDA. */
    private static String firmar(Map<String, String> parametros) throws Exception {
        var datos = new StringBuilder(URL_PUBLICA);
        parametros.keySet().stream().sorted().forEach(k -> datos.append(k).append(parametros.get(k)));
        var mac = javax.crypto.Mac.getInstance("HmacSHA1");
        mac.init(new javax.crypto.spec.SecretKeySpec(TOKEN.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA1"));
        return java.util.Base64.getEncoder()
                .encodeToString(mac.doFinal(datos.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private static TwilioPropiedades propiedades(String urlPublica) {
        return new TwilioPropiedades("AC00000000000000000000000000000000", TOKEN, "+17372212163", urlPublica, 1600);
    }
}
