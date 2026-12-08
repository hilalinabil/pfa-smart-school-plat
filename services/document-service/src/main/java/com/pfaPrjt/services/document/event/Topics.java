package com.pfaPrjt.services.document.event;

/** Kafka topics used by this service (created by infrastructure/kafka/create-topics.sh). */
public final class Topics {

    /** Published by this service, keyed by documentId (contracts/events/document.events.md). */
    public static final String DOCUMENT_EVENTS = "document.events";

    /** Published by the Ingestion Worker; consumed here to update the indexing status. */
    public static final String PROCESSING_RESULTS = "document.processing.results";

    /** Messages of document.processing.results that this service failed to process after retries. */
    public static final String PROCESSING_RESULTS_DLT = "document.processing.results.document-service.dlt";

    private Topics() {
    }
}
