package com.pmplugin4j.openapi;

import com.pmplugin4j.webmvc.PmPluginRequestMappingHandlerMapping;
import java.util.List;
import java.util.Map;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

@ControllerAdvice
final class PluginSwaggerUiAdvice implements ResponseBodyAdvice<Map<String, Object>> {

    private static final String SWAGGER_CONFIG = "org.springdoc.webmvc.ui.SwaggerConfigResource";
    private final ObjectProvider<PmPluginRequestMappingHandlerMapping> mappings;
    private final SpringDocConfigProperties springDocProperties;
    private final PluginOpenApiRegistrar registrar;

    // The @Bean factory supplies SpringDoc's auto-configured properties.
    @SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
    PluginSwaggerUiAdvice(ObjectProvider<PmPluginRequestMappingHandlerMapping> mappings,
            SpringDocConfigProperties springDocProperties, PluginOpenApiRegistrar registrar) {
        this.mappings = mappings;
        this.springDocProperties = springDocProperties;
        this.registrar = registrar;
    }

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return SWAGGER_CONFIG.equals(returnType.getContainingClass().getName());
    }

    @Override
    public Map<String, Object> beforeBodyWrite(Map<String, Object> body, MethodParameter returnType,
            MediaType contentType, Class<? extends HttpMessageConverter<?>> converterType, ServerHttpRequest request,
            ServerHttpResponse response) {
        PmPluginRequestMappingHandlerMapping mapping = mappings.getIfAvailable();
        if (body == null || mapping == null) {
            return body;
        }
        List<String> pluginIds = PluginSwaggerGroups.publishedIds(mapping.snapshotPluginsWithRoutes(), registrar);
        if (pluginIds.isEmpty()) {
            return body;
        }
        return PluginSwaggerGroups.addGroups(body, pluginIds, request.getURI().getRawPath(),
                springDocProperties.getApiDocs().getPath());
    }
}
