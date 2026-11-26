package com.sant1sz.preguntale.whatsapp;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.twilio.http.HttpClient;
import com.twilio.http.TwilioRestClient;
import com.twilio.rest.api.v2010.account.Message;
import com.twilio.type.PhoneNumber;

/** Envía mensajes de WhatsApp con la API REST de Mensajes de Twilio (SDK oficial). */
@Component
@ConditionalOnBooleanProperty("whatsapp.habilitado")
@ConditionalOnProperty(name = "whatsapp.proveedor", havingValue = "twilio", matchIfMissing = true)
public class ClienteTwilio implements CanalWhatsApp {

    private final TwilioRestClient twilio;
    private final PhoneNumber remitente;
    private final int maximoCaracteres;

    @Autowired
    public ClienteTwilio(TwilioPropiedades propiedades) {
        this(propiedades, null);
    }

    /** Las pruebas pasan un HttpClient falso para ver lo que se enviaría sin salir a internet. */
    ClienteTwilio(TwilioPropiedades propiedades, HttpClient http) {
        propiedades.validar();
        var builder = new TwilioRestClient.Builder(propiedades.accountSid(), propiedades.authToken());
        if (http != null) {
            builder.httpClient(http);
        }
        this.twilio = builder.build();
        this.remitente = new PhoneNumber(direccion(propiedades.numeroWhatsapp()));
        this.maximoCaracteres = propiedades.maximoCaracteresPorMensaje();
    }

    @Override
    public String nombre() {
        return "Twilio";
    }

    @Override
    public void enviarTexto(String telefono, String texto) {
        Message.creator(new PhoneNumber(direccion(telefono)), remitente, texto).create(twilio);
    }

    @Override
    public int maximoCaracteresPorMensaje() {
        return maximoCaracteres;
    }

    /** Twilio identifica los números de WhatsApp como whatsapp:+573001234567. */
    static String direccion(String numero) {
        return "whatsapp:+" + WhatsAppPropiedades.soloDigitos(numero);
    }
}
