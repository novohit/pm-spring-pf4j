package com.pmplugin4j.openapi;

import com.pmplugin4j.lifecycle.BuiltInPluginResourceRegistrar;
import com.pmplugin4j.lifecycle.PluginLifecyclePhase;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/** Registers plugin document eligibility without generating or caching OpenAPI documents. */
public final class PluginOpenApiRegistrar implements BuiltInPluginResourceRegistrar {

    // TODO: Invalidate the aggregate OpenAPI cache on publication changes and rebuild it on the next request.
    private final Set<String> documentedPlugins = ConcurrentHashMap.newKeySet();

    @Override
    public Set<PluginLifecyclePhase> phases() {
        return Set.of(PluginLifecyclePhase.AFTER_CONTEXT_REFRESH, PluginLifecyclePhase.BEFORE_CONTEXT_CLOSE);
    }

    @Override
    public int order() {
        return 11;
    }

    @Override
    public void onAfterContextRefresh(AnnotationConfigApplicationContext pluginContext) {
        documentedPlugins.add(pluginContext.getId());
    }

    @Override
    public void onBeforeContextClose(AnnotationConfigApplicationContext pluginContext) {
        documentedPlugins.remove(pluginContext.getId());
    }

    public boolean isDocumented(String pluginId) {
        return documentedPlugins.contains(pluginId);
    }
}
