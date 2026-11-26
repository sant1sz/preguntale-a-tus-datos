package com.sant1sz.preguntale.whatsapp;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración del proveedor Twilio (entorno de prueba "Try out WhatsApp").
 * account-sid y auth-token van SOLO en application-local.properties.
 *
 * @param accountSid                 Account SID de la consola de Twilio (empieza por AC)
 * @param authToken                  Auth Token: firma los webhooks y autoriza el envío
 * @param numeroWhatsapp             número de WhatsApp de Twilio que envía las respuestas (+17372212163)
 * @param urlPublicaWebhook          URL pública EXACTA que tiene Twilio en "When a message comes in"
 *                                   (la del túnel). La firma se calcula sobre ella, no sobre la URL que ve Spring
 * @param maximoCaracteresPorMensaje Twilio acepta hasta 1600 caracteres por mensaje de WhatsApp
 */
@ConfigurationProperties("twilio")
public record TwilioPropiedades(
        String accountSid,
        String authToken,
        String numeroWhatsapp,
        String urlPublicaWebhook,
        @DefaultValue("1600") int maximoCaracteresPorMensaje) {

    /** Falla al arrancar si falta algo (sin mostrar los valores). */
    public void validar() {
        List<String> faltan = new ArrayList<>();
        if (vacio(accountSid)) faltan.add("twilio.account-sid");
        if (vacio(authToken)) faltan.add("twilio.auth-token");
        if (WhatsAppPropiedades.soloDigitos(numeroWhatsapp).isEmpty()) faltan.add("twilio.numero-whatsapp");
        if (vacio(urlPublicaWebhook)) faltan.add("twilio.url-publica-webhook");
        if (!faltan.isEmpty()) {
            throw new IllegalStateException("WhatsApp con Twilio está habilitado pero faltan propiedades: "
                    + String.join(", ", faltan) + " (las credenciales van en application-local.properties)");
        }
        if (!urlPublicaWebhook.startsWith("https://") && !urlPublicaWebhook.startsWith("http://")) {
            throw new IllegalStateException("twilio.url-publica-webhook debe ser la URL completa del túnel, "
                    + "por ejemplo https://algo.trycloudflare.com/webhook/twilio");
        }
        if (maximoCaracteresPorMensaje < 200 || maximoCaracteresPorMensaje > 1600) {
            throw new IllegalStateException("twilio.maximo-caracteres-por-mensaje debe estar entre 200 y 1600");
        }
    }

    private static boolean vacio(String valor) {
        return valor == null || valor.isBlank();
    }
}
