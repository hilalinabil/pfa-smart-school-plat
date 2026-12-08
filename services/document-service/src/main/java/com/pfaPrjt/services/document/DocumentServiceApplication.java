package com.pfaPrjt.services.document;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Document Service (README §5): the institutional document repository.
 *
 * <p>Owns documents, their versions and files, categories, access rules (visibility and
 * department) and the indexing status. It knows nothing about specific documents: any
 * accepted file uploaded through the API is handled the same way. After each upload it asks
 * the Ingestion Worker (Phase 5) to index the file, through Kafka.
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class DocumentServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(DocumentServiceApplication.class, args);
    }
}
