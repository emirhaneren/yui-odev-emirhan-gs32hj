package com.financial.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenAPIConfig {

    @Bean
    public OpenAPI financialSystemOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Finansal İşlem ve Para Transferi Sistemi")
                        .description("Finansal İşlem ve Para Transferi Sistemi API")
                        .version("v1")
                        .contact(new Contact()
                                .name("Emirhan Eren")));
    }
}