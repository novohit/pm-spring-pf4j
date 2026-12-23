package com.pmplugin4j.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pmplugin4j.config.PluginOpenApiAutoConfiguration;
import com.pmplugin4j.openapi.PluginOpenApiRegistrar;
import com.pmplugin4j.webflux.PmPluginWebFluxRequestMappingHandlerMapping;
import com.pmplugin4j.webmvc.PmPluginRequestMappingHandlerMapping;
import io.swagger.v3.oas.annotations.Hidden;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.customizers.OpenApiBuilderCustomizer;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.core.providers.SpringWebProvider;
import org.springdoc.core.service.OpenAPIService;
import org.springdoc.webflux.core.configuration.SpringDocWebFluxConfiguration;
import org.springdoc.webflux.ui.SwaggerConfig;
import org.springdoc.webmvc.core.configuration.MultipleOpenApiSupportConfiguration;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.web.reactive.WebFluxAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

class PluginOpenApiAutoConfigurationTest {

    private final WebApplicationContextRunner mvc = new WebApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(PluginOpenApiAutoConfiguration.class, SpringDocConfiguration.class,
                SpringDocConfigProperties.class, SpringDocWebMvcConfiguration.class, WebMvcAutoConfiguration.class,
                JacksonAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class))
        .withUserConfiguration(MvcHost.class)
        .withPropertyValues("springdoc.cache.disabled=true");

    @Test
    void mvcDocumentsCurrentRoutesAndSeparatesOperationsSharingAPathAndVerb() {
        mvc.withConfiguration(AutoConfigurations.of(MultipleOpenApiSupportConfiguration.class))
            .withPropertyValues("springdoc.group-configs[0].group=example",
                    "springdoc.group-configs[0].paths-to-match=/host/**")
            .run(host -> {
                MockMvc http = MockMvcBuilders.webAppContextSetup(host).build();
                PmPluginRequestMappingHandlerMapping mapping = host.getBean(PmPluginRequestMappingHandlerMapping.class);
                http.perform(get("/v3/api-docs")).andExpect(jsonPath("$.paths['/plugin/list']").doesNotExist());
                PluginOpenApiRegistrar registrar = host.getBean(PluginOpenApiRegistrar.class);
                try (AnnotationConfigApplicationContext plugin = pluginContext(host)) {
                    mapping.registerControllers("example", plugin);
                    try {
                        http.perform(get("/v3/api-docs/plugins/example")).andExpect(status().isNotFound());
                        registrar.onAfterContextRefresh(plugin);
                        http.perform(get("/v3/api-docs")).andExpect(jsonPath("$.paths['/plugin/list'].get").exists());
                        http.perform(get("/v3/api-docs/example"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.paths['/host/list'].get").exists())
                            .andExpect(jsonPath("$.paths['/plugin/list']").doesNotExist());
                        http.perform(get("/v3/api-docs/plugins/example"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.paths['/plugin/list'].get").exists())
                            .andExpect(jsonPath("$.paths['/host/list']").doesNotExist())
                            .andExpect(jsonPath("$.components.schemas.PluginPayload").exists())
                            .andExpect(jsonPath("$.components.schemas.HostPayload").doesNotExist());
                        registrar.onBeforeContextClose(plugin);
                        http.perform(get("/v3/api-docs/plugins/example")).andExpect(status().isNotFound());
                        http.perform(get("/plugin/list")).andExpect(status().isOk());
                    } finally {
                        registrar.onBeforeContextClose(plugin);
                        mapping.unregisterController("example");
                    }
                }
                http.perform(get("/v3/api-docs/plugins/example")).andExpect(status().isNotFound());
                http.perform(get("/v3/api-docs")).andExpect(jsonPath("$.paths['/plugin/list']").doesNotExist());
            });
    }

    @Test
    void webFluxDocumentsOnlyCurrentPluginRoutes() {
        new ReactiveWebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(PluginOpenApiAutoConfiguration.class, SpringDocConfiguration.class,
                    SpringDocConfigProperties.class, SpringDocWebFluxConfiguration.class,
                    WebFluxAutoConfiguration.class, JacksonAutoConfiguration.class, SwaggerConfig.class,
                    SwaggerUiConfigProperties.class, SwaggerUiOAuthProperties.class,
                    org.springdoc.webflux.core.configuration.MultipleOpenApiSupportConfiguration.class))
            .withUserConfiguration(FluxHost.class)
            .withPropertyValues("springdoc.cache.disabled=true", "springdoc.group-configs[0].group=example",
                    "springdoc.group-configs[0].display-name=example",
                    "springdoc.group-configs[0].paths-to-match=/host/**")
            .run(host -> {
                WebTestClient http = WebTestClient.bindToApplicationContext(host).build();
                PmPluginWebFluxRequestMappingHandlerMapping mapping = host
                    .getBean(PmPluginWebFluxRequestMappingHandlerMapping.class);
                http.get()
                    .uri("/v3/api-docs")
                    .exchange()
                    .expectStatus()
                    .isOk()
                    .expectBody()
                    .jsonPath("$.paths['/plugin/list']")
                    .doesNotExist();
                PluginOpenApiRegistrar registrar = host.getBean(PluginOpenApiRegistrar.class);
                try (AnnotationConfigApplicationContext plugin = pluginContext(host)) {
                    mapping.registerControllers("example", plugin);
                    try {
                        registrar.onAfterContextRefresh(plugin);
                        http.get()
                            .uri("/v3/api-docs/swagger-config")
                            .exchange()
                            .expectStatus()
                            .isOk()
                            .expectBody()
                            .jsonPath("$.urls[?(@.name == 'example' && @.url == '/v3/api-docs/example')]")
                            .isNotEmpty()
                            .jsonPath(
                                    "$.urls[?(@.name == 'example (plugin)' && @.url == '/v3/api-docs/plugins/example')]")
                            .isNotEmpty();
                        http.get()
                            .uri("/v3/api-docs/plugins/example")
                            .exchange()
                            .expectStatus()
                            .isOk()
                            .expectBody()
                            .jsonPath("$.paths['/plugin/list'].get")
                            .exists()
                            .jsonPath("$.paths['/host/list']")
                            .doesNotExist()
                            .jsonPath("$.components.schemas.PluginPayload")
                            .exists()
                            .jsonPath("$.components.schemas.HostPayload")
                            .doesNotExist();
                    } finally {
                        registrar.onBeforeContextClose(plugin);
                        mapping.unregisterHandlerMethods("example");
                    }
                }
                http.get().uri("/v3/api-docs/plugins/example").exchange().expectStatus().isNotFound();
                http.get()
                    .uri("/v3/api-docs/swagger-config")
                    .exchange()
                    .expectStatus()
                    .isOk()
                    .expectBody()
                    .jsonPath("$.urls[?(@.url == '/v3/api-docs/plugins/example')]")
                    .isEmpty()
                    .jsonPath("$.urls[?(@.url == '/v3/api-docs/example')]")
                    .isNotEmpty();
            });
    }

    @Test
    void cachedBuilderDoesNotRetainUnloadedPluginControllers() {
        mvc.withUserConfiguration(ObservedBuilder.class)
            .withPropertyValues("springdoc.cache.disabled=false")
            .run(host -> {
                assertThat(host).doesNotHaveBean("pluginSwaggerUiAdvice");
                MockMvc http = MockMvcBuilders.webAppContextSetup(host).build();
                PmPluginRequestMappingHandlerMapping mapping = host.getBean(PmPluginRequestMappingHandlerMapping.class);
                PluginOpenApiRegistrar registrar = host.getBean(PluginOpenApiRegistrar.class);
                AtomicReference<OpenAPIService> observedBuilder = host.getBean(ObservedBuilder.class).observedService;
                final OpenAPIService firstBuilder;
                final Object pluginController;
                final Object otherPluginController;
                try (AnnotationConfigApplicationContext plugin = pluginContext(host)) {
                    pluginController = plugin.getBean(PluginController.class);
                    otherPluginController = plugin.getBean(PluginCollision.class);
                    mapping.registerControllers("example", plugin);
                    registrar.onAfterContextRefresh(plugin);
                    try {
                        http.perform(get("/v3/api-docs/plugins/example").locale(Locale.ENGLISH))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.paths['/host/list']").doesNotExist());
                        http.perform(get("/v3/api-docs").locale(Locale.ENGLISH))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.paths['/host/list'].get").exists())
                            .andExpect(jsonPath("$.paths['/plugin/list'].get").exists())
                            .andExpect(jsonPath("$.paths['/collision'].get").exists())
                            .andExpect(jsonPath("$.paths['/hidden']").doesNotExist());
                        firstBuilder = observedBuilder.get();
                    } finally {
                        registrar.onBeforeContextClose(plugin);
                        mapping.unregisterController("example");
                    }
                }
                assertThat(firstBuilder.getMappingsMap().values()).doesNotContain(pluginController,
                        otherPluginController);
                http.perform(get("/v3/api-docs").locale(Locale.GERMAN))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.paths['/plugin/list']").doesNotExist());
                assertThat(observedBuilder.get()).isSameAs(firstBuilder);
                assertThat(firstBuilder.getMappingsMap()).doesNotContainKey(pluginController.toString());
            });
    }

    @Configuration(proxyBeanMethods = false)
    static class ObservedBuilder {

        private final AtomicReference<OpenAPIService> observedService = new AtomicReference<>();

        @Bean
        OpenApiBuilderCustomizer rememberBuilder() {
            return observedService::set;
        }
    }

    @Test
    void skipsPluginDocumentsWhenPluginSystemOrSpringDocIsDisabled() {
        mvc.withPropertyValues("pm.pf4j.enabled=false")
            .run(host -> assertThat(host).doesNotHaveBean("pmPluginOpenApiSupport"));
        mvc.withPropertyValues("springdoc.api-docs.enabled=false")
            .run(host -> assertThat(host).doesNotHaveBean("pmPluginOpenApiSupport"));
        new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(PluginOpenApiAutoConfiguration.class))
            .withClassLoader(new FilteredClassLoader("org.springdoc"))
            .run(host -> {
                assertThat(host).hasNotFailed();
                assertThat(host).doesNotHaveBean(SpringWebProvider.class);
            });
    }

    private static AnnotationConfigApplicationContext pluginContext(ApplicationContext host) {
        AnnotationConfigApplicationContext plugin = new AnnotationConfigApplicationContext();
        plugin.setId("example");
        plugin.setParent(host);
        plugin.register(PluginController.class, PluginCollision.class, HiddenPluginController.class);
        plugin.refresh();
        return plugin;
    }

    @Configuration(proxyBeanMethods = false)
    @Import({HostController.class, HostCollision.class})
    static class MvcHost {

        @Bean
        PmPluginRequestMappingHandlerMapping pluginMapping() {
            PmPluginRequestMappingHandlerMapping mapping = new PmPluginRequestMappingHandlerMapping();
            mapping.setOrder(-1);
            return mapping;
        }
    }

    @Configuration(proxyBeanMethods = false)
    @Import({HostController.class, HostCollision.class})
    static class FluxHost {

        @Bean
        PmPluginWebFluxRequestMappingHandlerMapping pluginMapping() {
            PmPluginWebFluxRequestMappingHandlerMapping mapping = new PmPluginWebFluxRequestMappingHandlerMapping();
            mapping.setOrder(-1);
            return mapping;
        }
    }

    static class SharedController {

        @GetMapping("/list")
        public String list() {
            return "result";
        }
    }

    @RestController
    @RequestMapping("/host")
    static class HostController extends SharedController {
    }

    @RestController
    @RequestMapping("/plugin")
    static class PluginController extends SharedController {

        @Override
        public String toString() {
            return "plugin controller";
        }
    }

    @RestController
    static class HostCollision {

        @GetMapping(value = "/collision", headers = "X-Variant=host")
        public HostPayload details() {
            return new HostPayload("host");
        }
    }

    @RestController
    static class PluginCollision {

        @GetMapping(value = "/collision", headers = "X-Variant=plugin")
        public PluginPayload details() {
            return new PluginPayload("plugin");
        }

        @Override
        public String toString() {
            return "plugin controller";
        }
    }

    @Hidden
    @RestController
    static class HiddenPluginController {

        @GetMapping("/hidden")
        public String hidden() {
            return "hidden";
        }

        @Override
        public String toString() {
            return "plugin controller";
        }
    }

    record HostPayload(String host) {
    }

    record PluginPayload(String plugin) {
    }
}
