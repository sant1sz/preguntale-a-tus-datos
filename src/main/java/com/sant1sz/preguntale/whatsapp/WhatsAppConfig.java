package com.sant1sz.preguntale.whatsapp;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({ WhatsAppPropiedades.class, TwilioPropiedades.class })
public class WhatsAppConfig {
}
