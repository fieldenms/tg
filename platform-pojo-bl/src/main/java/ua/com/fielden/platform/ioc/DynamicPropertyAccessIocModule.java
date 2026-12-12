package ua.com.fielden.platform.ioc;

import com.google.inject.AbstractModule;
import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.Provides;
import ua.com.fielden.platform.basic.config.Workflows;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.DynamicPropertyAccess;
import ua.com.fielden.platform.entity.indexer.CachingPropertyIndexerImpl;
import ua.com.fielden.platform.entity.indexer.IPropertyIndexer;
import ua.com.fielden.platform.entity.indexer.PropertyIndexerImpl;
import ua.com.fielden.platform.parser.IValueParser;

import java.util.Map;
import java.util.Properties;

import static java.util.Objects.requireNonNull;
import static ua.com.fielden.platform.parser.IValueParser.enumIgnoreCaseParser;
import static ua.com.fielden.platform.parser.IValueParser.propertyParser;

/// This module binds [DynamicPropertyAccess] and its dependencies.
///
/// This module can optionally be configured with [#options()], which produces another _configuration_ module that needs to be explicitly installed.
/// Configuration is entirely optional.
///
/// #### Configurable caching
///
/// Performance of [DynamicPropertyAccess] heavily relies on caching.
/// This module supports cache configuration with [Properties].
///
/// Supported options:
/// * `dynamicPropertyAccess.caching` - one of [Options.Caching];
///
public final class DynamicPropertyAccessIocModule extends AbstractPlatformIocModule {

    public static final class Options extends AbstractModule {

        public static final String PROPERTY_PREFIX = "dynamicPropertyAccess";

        public static final String CACHING_PROPERTY = String.join(".", PROPERTY_PREFIX, "caching");
        private final IValueParser<Properties, Caching> cachingPropertyParser =
                propertyParser(CACHING_PROPERTY, enumIgnoreCaseParser(Caching.values()), Caching.AUTO);

        public final Caching caching;

        public enum Caching { ENABLED, DISABLED, AUTO }

        private Options(final Caching caching) {
            requireNonNull(caching);
            this.caching = caching;
        }

        @Override
        protected void configure() {
            bind(Options.class).toInstance(this);
        }

        public Options fromProperties(final Properties properties) {
            return new Options(cachingPropertyParser.apply(properties).getOrThrow());
        }

        public Options fromMap(final Map<String, ?> map) {
            final var properties = new Properties();
            properties.putAll(map);
            return fromProperties(properties);
        }

        /// Explicitly controls the use of caching, bypassing the standard choice based on the active [workflow][Workflows].
        ///
        public Options caching(final Caching value) {
            return new Options(value);
        }

    }

    public static Options options() {
        return new Options(Options.Caching.AUTO);
    }

    private Options getOptions(final Injector injector) {
        if (injector.getExistingBinding(Key.get(Options.class)) != null) {
            return injector.getInstance(Options.class);
        } else {
            return options();
        }
    }

    @Override
    protected void configure() {
        requestStaticInjection(AbstractEntity.class);
    }

    @Provides
    IPropertyIndexer providePropertyIndexer(final Workflows workflow, final Injector injector) {
        final Options options = getOptions(injector);
        return switch (options.caching) {
            case ENABLED -> new CachingPropertyIndexerImpl();
            case DISABLED -> new PropertyIndexerImpl();
            case AUTO -> switch (workflow) {
                case deployment, vulcanizing -> new CachingPropertyIndexerImpl();
                // Caching during development can be enabled if we can guarantee that it won't get in the way of redefining entity types at runtime.
                // So which entity types can be redefined?
                // 1. Canonical entity types – if HotSpot is used, then no, because it doesn't support structural changes.
                //    If JBR (JetBrains Runtime) is used, then canonical entity types can indeed be redefined: properties can be removed, added and modified.
                //    However, the implications of such changes are far too wide, and they would also affect other parts of the system (e.g., metadata).
                //    Therefore, since this is not supported yet, we need not worry about it here.
                // 2. Generated entity types – any live changes should result in generation of new entity types (e.g., modifying an entity centre configuration).
                //    Since those types will be new, old cached types would not get in the way.
                // Therefore, for now caching can be used in the development workflow.
                case development -> new CachingPropertyIndexerImpl();
            };
        };
    }

}
