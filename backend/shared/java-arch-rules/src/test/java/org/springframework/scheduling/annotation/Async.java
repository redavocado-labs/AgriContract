package org.springframework.scheduling.annotation;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** Test stand-in with Spring's name, like {@link Scheduled}. */
@Retention(RetentionPolicy.RUNTIME)
public @interface Async {}
