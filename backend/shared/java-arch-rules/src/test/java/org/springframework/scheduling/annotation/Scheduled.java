package org.springframework.scheduling.annotation;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** Test stand-in with Spring's name: LayerRules matches inbound adapters by annotation name, not by classpath. */
@Retention(RetentionPolicy.RUNTIME)
public @interface Scheduled {}
