package com.agricontract.escrow.infrastructure;

import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;

import java.nio.file.Path;

/** Gives every test context the signing key the service refuses to start without (META-INF/spring.factories). */
public class TestSigningKeyInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    public static final Path KEYSTORE = TestSigningKeystore.create();

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        TestPropertyValues.of("document-signing.keystore-path=" + KEYSTORE,
                "document-signing.keystore-password=" + TestSigningKeystore.PASSWORD).applyTo(context);
    }
}
