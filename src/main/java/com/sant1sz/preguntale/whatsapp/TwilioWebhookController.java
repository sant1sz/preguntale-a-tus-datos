package com.sant1sz.preguntale.whatsapp;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.sant1sz.preguntale.whatsapp.NotificacionWhatsApp.MensajeEntrante;
import com.twilio.security.RequestValidator;

/**
 * Webhook de Twilio ("When a message comes in"). Twilio envía un formulario con From
 * (whatsapp:+57…), Body y MessageSid, firmado en X-Twilio-Signature.
 * Espera respuesta en ~15 segundos: se contesta TwiML vacío enseguida y la respuesta del asistente
 * se envía después con la API REST.
 */
@RestController
@RequestMapping("/webhook/twilio")
@ConditionalOnBooleanProperty("whatsapp.habilitado")
@ConditionalOnProperty(name = "whatsapp.proveedor", havingValue = "twilio", matchIfMissing = true)
public class TwilioWebhookController {

    private static final Logger log = LoggerFactory.getLogger(TwilioWebhookController.class);

    static final String TWIML_VACIO = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Response/>";

    private final RequestValidator validador;
    private final String urlPublica;
    private final RegistroMensajes registro;
    private final ProcesadorMensajes procesador;

    public TwilioWebhookController(TwilioPropiedades propiedades, RegistroMensajes registro,
            ProcesadorMensajes procesador) {
        propiedades.validar();
        this.validador = new RequestValidator(propiedades.authToken());
        this.urlPublica = propiedades.urlPublicaWebhook();
        this.registro = registro;
        this.procesador = procesador;
    }

    @PostMapping(consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<String> recibir(
            @RequestHeader(name = "X-Twilio-Signature", required = false) String firma,
            @RequestParam MultiValueMap<String, String> formulario) {
        Map<String, String> parametros = formulario.toSingleValueMap();
        // Se firma con la URL pública del túnel: detrás del túnel Spring ve http://localhost:8080/...
        if (firma == null || !validador.validate(urlPublica, parametros, firma)) {
            log.warn("Twilio: aviso rechazado por firma inválida o ausente. Revisa que "
                    + "twilio.url-publica-webhook sea exactamente la URL configurada en Twilio.");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        String id = parametros.get("MessageSid");
        String telefono = parametros.get("From");
        if (id == null || telefono == null) {
            log.info("Twilio: aviso sin MessageSid o From; se ignora.");
        } else if (registro.esNuevo(id)) {
            procesador.encolar(new MensajeEntrante(id, telefono, tipo(parametros), parametros.get("Body")));
        } else {
            log.info("Twilio: mensaje repetido {}; se ignora.", id);
        }
        return twimlVacio();
    }

    /** Fotos, audios o ubicaciones llegan sin texto en Body. */
    private static String tipo(Map<String, String> parametros) {
        String body = parametros.get("Body");
        boolean tieneMedios = !"0".equals(parametros.getOrDefault("NumMedia", "0"));
        return tieneMedios && (body == null || body.isBlank()) ? "media" : "text";
    }

    private static ResponseEntity<String> twimlVacio() {
        return ResponseEntity.ok().contentType(MediaType.TEXT_XML).body(TWIML_VACIO);
    }
}
