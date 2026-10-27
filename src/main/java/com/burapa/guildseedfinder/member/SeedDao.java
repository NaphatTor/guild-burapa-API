package com.burapa.guildseedfinder.member;

import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Repository
public class SeedDao {
    private final Firestore firestore;

    public SeedDao(Firestore firestore) { this.firestore = firestore; }

    public SeedInventory load(String memberId) {
        var memberRef = firestore.collection("members").document(memberId);
        try {
            return firestore.runTransaction(transaction -> {
                long version = activeVersion(transaction.get(memberRef).get());
                var documents = transaction.get(memberRef.collection("seeds")).get().getDocuments();
                var flowerIds = documents.stream().map(DocumentSnapshot::getId).sorted().toList();
                return new SeedInventory(memberId, version, flowerIds);
            }).get(15, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException exception) {
            throw mappedFailure(exception);
        } catch (TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }

    public SeedInventory save(String memberId, long expectedVersion, List<String> flowerIds) {
        var memberRef = firestore.collection("members").document(memberId);
        CollectionReference seeds = memberRef.collection("seeds");
        try {
            return firestore.runTransaction(transaction -> {
                long version = activeVersion(transaction.get(memberRef).get());
                if (version != expectedVersion) throw new ConflictException();
                var currentDocuments = transaction.get(seeds).get().getDocuments();
                Set<String> current = new HashSet<>();
                for (var document : currentDocuments) current.add(document.getId());
                Set<String> desired = new HashSet<>(flowerIds);
                for (String flowerId : desired) {
                    var flower = transaction.get(firestore.collection("flowers").document(flowerId)).get();
                    if (!flower.exists() || !Boolean.TRUE.equals(flower.getBoolean("active")))
                        throw new InvalidRequestException();
                }
                if (current.equals(desired)) return new SeedInventory(memberId, version, flowerIds.stream().sorted().toList());
                for (String flowerId : current) if (!desired.contains(flowerId))
                    transaction.delete(seeds.document(flowerId));
                for (String flowerId : desired) if (!current.contains(flowerId))
                    transaction.create(seeds.document(flowerId), Map.of(
                            "flowerId", flowerId, "createdAt", FieldValue.serverTimestamp()));
                transaction.update(memberRef, Map.of("seedVersion", version + 1,
                        "updatedAt", FieldValue.serverTimestamp()));
                return new SeedInventory(memberId, version + 1, flowerIds.stream().sorted().toList());
            }).get(20, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException exception) {
            throw mappedFailure(exception);
        } catch (TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }

    private static long activeVersion(DocumentSnapshot document) {
        if (!document.exists() || !Boolean.TRUE.equals(document.getBoolean("active")))
            throw new ResourceNotFoundException();
        Object rawVersion = document.get("seedVersion");
        if (!(rawVersion instanceof Number version) || version.longValue() < 0
                || version.doubleValue() != version.longValue()) throw new DataUnavailableException();
        return version.longValue();
    }

    private static RuntimeException mappedFailure(ExecutionException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConflictException conflict) return conflict;
            if (cause instanceof ResourceNotFoundException missing) return missing;
            if (cause instanceof InvalidRequestException invalid) return invalid;
            if (cause instanceof DataUnavailableException unavailable) return unavailable;
        }
        return new DataUnavailableException();
    }
}
