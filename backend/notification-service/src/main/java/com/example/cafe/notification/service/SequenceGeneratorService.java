package com.example.cafe.notification.service;

import com.example.cafe.notification.document.CounterDocument;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

/**
 * Sinh ID số nguyên tăng dần (Long) nguyên tử qua collection `counters` bằng MongoDB findAndModify ($inc + upsert)
 * để giữ nguyên hợp đồng API `AppNotification.id: number` với frontend.
 */
@Service
public class SequenceGeneratorService {

    public static final String NOTIFICATIONS_SEQUENCE = "notifications";

    private final MongoTemplate mongoTemplate;

    public SequenceGeneratorService(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    public long nextSequence(String seqName) {
        Query query = Query.query(Criteria.where("_id").is(seqName));
        Update update = new Update().inc("seq", 1L);
        FindAndModifyOptions options = FindAndModifyOptions.options().returnNew(true).upsert(true);
        CounterDocument counter = mongoTemplate.findAndModify(query, update, options, CounterDocument.class);
        return counter != null ? counter.getSeq() : 1L;
    }
}

