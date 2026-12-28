package com.damianp.hookstream.api;

import com.damianp.hookstream.config.OpenApiConfig;
import com.damianp.hookstream.service.DeliveryService;
import com.damianp.hookstream.service.EndpointService;
import com.damianp.hookstream.service.EventService;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.configuration.SpringDocSpecPropertiesConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasKey;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {EndpointController.class, EventController.class, DeliveryController.class})
@Import(OpenApiConfig.class)
@ImportAutoConfiguration({
        SpringDocConfigProperties.class,
        SpringDocConfiguration.class,
        SpringDocSpecPropertiesConfiguration.class,
        SpringDocWebMvcConfiguration.class
})
class OpenApiTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    EndpointService endpointService;

    @MockitoBean
    EventService eventService;

    @MockitoBean
    DeliveryService deliveryService;

    @Test
    void exposesOpenApiSpecWithCorePaths() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists())
                .andExpect(jsonPath("$.info.title").value("HookStream Engine API"))
                .andExpect(jsonPath("$.paths", hasKey("/api/v1/endpoints")))
                .andExpect(jsonPath("$.paths", hasKey("/api/v1/events")))
                .andExpect(jsonPath("$.paths", hasKey("/api/v1/deliveries")))
                .andExpect(jsonPath("$.paths", hasKey("/api/v1/deliveries/{id}/replay")))
                .andExpect(jsonPath("$.paths", hasKey("/api/v1/deliveries/dead-letters/replay")));
    }
}
