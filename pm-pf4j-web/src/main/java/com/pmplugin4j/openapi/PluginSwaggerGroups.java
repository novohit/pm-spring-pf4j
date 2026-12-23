package com.pmplugin4j.openapi;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springdoc.core.properties.AbstractSwaggerUiConfigProperties.SwaggerUrl;
import org.springframework.web.util.UriComponentsBuilder;

final class PluginSwaggerGroups {

    private PluginSwaggerGroups() {
    }

    static List<String> publishedIds(Collection<String> pluginIds, PluginOpenApiRegistrar registrar) {
        return pluginIds.stream().filter(registrar::isDocumented).sorted().toList();
    }

    static Map<String, Object> addGroups(Map<?, ?> body, List<String> pluginIds, String requestPath, String docsPath) {
        Map<String, Object> configuration = new LinkedHashMap<>();
        body.forEach((key, value) -> configuration.put((String) key, value));
        List<Object> urls = new ArrayList<>();
        String configSuffix = docsPath + "/swagger-config";
        String prefix = requestPath.endsWith(configSuffix)
                ? requestPath.substring(0, requestPath.length() - configSuffix.length()) : "";
        Object singleUrl = configuration.remove("url");
        if (configuration.get("urls") instanceof Collection<?> existing) {
            urls.addAll(existing);
        }
        if (urls.isEmpty()) {
            urls.add(Map.of("name", "All APIs", "url", singleUrl instanceof String url ? url : prefix + docsPath));
            configuration.putIfAbsent("urls.primaryName", "All APIs");
        }
        for (String pluginId : pluginIds) {
            String name = urls.stream().anyMatch(entry -> hasName(entry, pluginId)) ? pluginId + " (plugin)" : pluginId;
            String url = UriComponentsBuilder.fromPath(prefix + docsPath + PluginOpenApiSupport.PLUGIN_PATH)
                .pathSegment(pluginId)
                .build()
                .encode()
                .toUriString();
            urls.add(Map.of("name", name, "url", url));
        }
        configuration.put("urls", urls);
        return configuration;
    }

    private static boolean hasName(Object entry, String name) {
        return entry instanceof SwaggerUrl url ? name.equals(url.getDisplayName())
                : entry instanceof Map<?, ?> map && name.equals(map.get("name"));
    }
}
