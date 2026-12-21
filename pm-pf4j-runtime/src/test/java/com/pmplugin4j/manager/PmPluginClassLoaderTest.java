package com.pmplugin4j.manager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pf4j.DefaultPluginDescriptor;
import org.pf4j.DefaultPluginManager;
import org.pf4j.PluginDependency;
import org.slf4j.LoggerFactory;

class PmPluginClassLoaderTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void queriesParentClassLoaderOnlyOnceOnMissingClass() throws Exception {
        String hiddenLambdaClassName = "org.springframework.boot.validation.beanvalidation.MethodValidationExcludeFilter$$Lambda.0x000000003c6fac80";
        AtomicInteger parentLookupCount = new AtomicInteger();
        ClassLoader countingParent = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (hiddenLambdaClassName.equals(name)) {
                    parentLookupCount.incrementAndGet();
                    throw new ClassNotFoundException(name);
                }
                return super.loadClass(name, resolve);
            }
        };

        DefaultPluginManager pluginManager = new DefaultPluginManager(temporaryDirectory);
        DefaultPluginDescriptor descriptor = new DefaultPluginDescriptor("example", null, "example.Plugin", "1.0.0",
                null, null, null);

        try (PmPluginClassLoader classLoader = new PmPluginClassLoader(pluginManager, descriptor, countingParent)) {
            ClassNotFoundException exception = assertThrows(ClassNotFoundException.class,
                    () -> classLoader.loadClass(hiddenLambdaClassName));

            assertEquals(hiddenLambdaClassName, exception.getMessage());
            assertEquals(1, parentLookupCount.get());
        }
    }

    @Test
    void logsOnlyFinalMissAtTraceLevel() throws Exception {
        Logger logger = (Logger) LoggerFactory.getLogger(PmPluginClassLoader.class);
        Level previousLevel = logger.getLevel();
        ListAppender<ILoggingEvent> events = new ListAppender<>();
        events.start();
        logger.setLevel(Level.TRACE);
        logger.addAppender(events);
        DefaultPluginDescriptor descriptor = new DefaultPluginDescriptor("example", null, "example.Plugin", "1.0.0",
                null, null, null);

        try (PmPluginClassLoader classLoader = new PmPluginClassLoader(new DefaultPluginManager(temporaryDirectory),
                descriptor, getClass().getClassLoader())) {
            assertSame(String.class, classLoader.loadClass(String.class.getName()));
            String missingClassName = "example.Missing";
            assertThrows(ClassNotFoundException.class, () -> classLoader.loadClass(missingClassName));

            assertEquals(1, events.list.size());
            ILoggingEvent event = events.list.getFirst();
            assertEquals(Level.TRACE, event.getLevel());
            assertEquals(missingClassName, event.getArgumentArray()[0]);
        } finally {
            logger.detachAppender(events);
            logger.setLevel(previousLevel);
            events.stop();
        }
    }

    @Test
    void prefersPluginClassOverDependencyAndFallsBackWhenPluginClassIsMissing() throws Exception {
        Path classDirectory = copyFixtureClass();
        ClassLoader parent = ClassLoader.getPlatformClassLoader();
        DefaultPluginDescriptor dependency = new DefaultPluginDescriptor("dep-plugin", null, "example.Dependency",
                "1.0.0", null, null, null);
        try (PmPluginClassLoader dependencyLoader = new PmPluginClassLoader(
                new DefaultPluginManager(temporaryDirectory), dependency, parent)) {
            dependencyLoader.addURL(classDirectory.toUri().toURL());

            DefaultPluginManager pluginManager = new DefaultPluginManager(temporaryDirectory) {
                @Override
                public ClassLoader getPluginClassLoader(String pluginId) {
                    if (dependency.getPluginId().equals(pluginId)) {
                        return dependencyLoader;
                    }
                    return super.getPluginClassLoader(pluginId);
                }
            };
            DefaultPluginDescriptor descriptor = new DefaultPluginDescriptor("example", null, "example.Plugin", "1.0.0",
                    null, null, null);
            descriptor.addDependency(new PluginDependency(dependency.getPluginId()));

            try (PmPluginClassLoader withLocalClass = new PmPluginClassLoader(pluginManager, descriptor, parent);
                    PmPluginClassLoader withoutLocalClass = new PmPluginClassLoader(pluginManager, descriptor,
                            parent)) {
                withLocalClass.addURL(classDirectory.toUri().toURL());
                String name = Fixture.class.getName();

                assertSame(withLocalClass, withLocalClass.loadClass(name, true).getClassLoader());
                Class<?> resolved = withoutLocalClass.loadClass(name, true);
                assertSame(dependencyLoader, resolved.getClassLoader());
                assertSame(dependencyLoader.loadClass(name), resolved);
            }
        }
    }

    @Test
    void prefersHostClassWhenPluginContainsSameBinaryName() throws Exception {
        Path classDirectory = copyFixtureClass();
        DefaultPluginManager pluginManager = new DefaultPluginManager(temporaryDirectory);
        DefaultPluginDescriptor descriptor = new DefaultPluginDescriptor("example", null, "example.Plugin", "1.0.0",
                null, null, null);

        try (PmPluginClassLoader classLoader = new PmPluginClassLoader(pluginManager, descriptor,
                Fixture.class.getClassLoader())) {
            classLoader.addURL(classDirectory.toUri().toURL());

            assertSame(Fixture.class, classLoader.loadClass(Fixture.class.getName()));
        }
    }

    @Test
    void loadsBootstrapClassWithoutParent() throws Exception {
        DefaultPluginManager pluginManager = new DefaultPluginManager(temporaryDirectory);
        DefaultPluginDescriptor descriptor = new DefaultPluginDescriptor("example", null, "example.Plugin", "1.0.0",
                null, null, null);

        try (PmPluginClassLoader classLoader = new PmPluginClassLoader(pluginManager, descriptor, null)) {
            assertSame(String.class, classLoader.loadClass(String.class.getName()));
        }
    }

    private Path copyFixtureClass() throws IOException {
        Path classDirectory = temporaryDirectory.resolve("classes");
        String resourceName = Fixture.class.getName().replace('.', '/') + ".class";
        Path classFile = classDirectory.resolve(resourceName);
        Files.createDirectories(classFile.getParent());
        try (InputStream bytecode = Fixture.class.getResourceAsStream("/" + resourceName)) {
            Files.copy(bytecode, classFile);
        }
        return classDirectory;
    }

    static final class Fixture {
    }
}
