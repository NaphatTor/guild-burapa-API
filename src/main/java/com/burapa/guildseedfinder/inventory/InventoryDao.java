package com.burapa.guildseedfinder.inventory;

import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Repository
public class InventoryDao {
    private final Firestore firestore;

    public InventoryDao(Firestore firestore) { this.firestore = firestore; }

    public List<SeedOwnership> listSeeds(List<String> activeMemberIds) {
        try {
            var pending = activeMemberIds.stream().map(memberId ->
                    firestore.collection("members").document(memberId).collection("seeds").get()).toList();
            var result = new ArrayList<SeedOwnership>();
            for (int index = 0; index < pending.size(); index++) {
                String memberId = activeMemberIds.get(index);
                for (var document : pending.get(index).get(10, TimeUnit.SECONDS).getDocuments()) {
                    if (!document.getId().equals(document.getString("flowerId")))
                        throw new DataUnavailableException();
                    result.add(new SeedOwnership(memberId, document.getId()));
                }
            }
            return result;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException | TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }
}
