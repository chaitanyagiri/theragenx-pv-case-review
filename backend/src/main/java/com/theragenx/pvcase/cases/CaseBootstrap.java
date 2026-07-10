package com.theragenx.pvcase.cases;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.theragenx.pvcase.cases.dto.CasePayload;
import com.theragenx.pvcase.cases.model.CaseRecord;
import java.io.IOException;
import java.io.InputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Seeds the initial case from the classpath at startup, through the same merge
 * pipeline as follow-ups (D4). Fails loud: a missing or malformed bootstrap file
 * aborts startup rather than leaving an empty service that reports healthy.
 */
@Component
public class CaseBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CaseBootstrap.class);
    private static final String BOOTSTRAP_RESOURCE = "/case_v1.json";

    private final CaseService caseService;
    private final ObjectMapper objectMapper;

    public CaseBootstrap(CaseService caseService, ObjectMapper objectMapper) {
        this.caseService = caseService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        try (InputStream in = getClass().getResourceAsStream(BOOTSTRAP_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(
                        "Bootstrap resource " + BOOTSTRAP_RESOURCE + " not found on classpath");
            }
            CasePayload payload = objectMapper.readValue(in, CasePayload.class);
            CaseRecord seeded = caseService.seed(payload);
            log.info("Bootstrapped case {} at version {}", seeded.caseId(), seeded.version());
        }
    }
}
