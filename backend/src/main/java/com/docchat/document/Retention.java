package com.docchat.document;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Deletes what is older than a day. Also runs at startup, because the free server sleeps when nobody visits. */
@Component
class Retention {

    private static final Logger log = LoggerFactory.getLogger(Retention.class);

    private final DocumentRepository documents;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;

    Retention(DocumentRepository documents, ApplicationEventPublisher events, TransactionTemplate transaction) {
        this.documents = documents;
        this.events = events;
        this.transaction = transaction;
    }

    @Scheduled(fixedDelayString = "PT1H")
    void deleteExpired() {
        transaction.executeWithoutResult(tx -> {
            var expired = documents.deleteExpired();
            // An answer given just before can still quote a document that has now expired.
            expired.forEach(events::publishEvent);
            events.publishEvent(new RetentionCheck());
            if (!expired.isEmpty()) {
                log.info("Deleted {} expired documents", expired.size());
            }
        });
    }
}
