package org.octri.omop_annotator.e2e;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.octri.omop_annotator.e2e.support.MockOmopDataSourceConfig;
import org.springframework.context.annotation.Import;

/**
 * Imports the guards that keep real OMOP data out ({@link MockOmopDataSourceConfig}). Use via
 * {@link AbstractE2eTest}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import(MockOmopDataSourceConfig.class)
public @interface MockOmopDataSource {
}
