package com.burapa.guildseedfinder.registration.service;

import com.burapa.guildseedfinder.admin.common.AdminAccess;
import com.burapa.guildseedfinder.admin.common.AdminFirestore;
import com.burapa.guildseedfinder.admin.common.AdminRequests;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.*;
import com.google.cloud.firestore.*;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class RegistrationService {
    public record Registration(String uid, String gameName, String email, String status) {}
    private final Firestore db;
    private final FirebaseAuth auth;

    public RegistrationService(Firestore db, FirebaseAuth auth) { this.db = db; this.auth = auth; }

    public Registration status(String uid) {
        String email = googleEmail(uid);
        com.google.cloud.firestore.DocumentSnapshot doc = AdminFirestore.await(db.collection("registrations").document(uid).get());
        if (doc.exists()) return read(doc);
        boolean hasProfile = AdminFirestore.await(db.collection("users").document(uid).get()).exists();
        return new Registration(uid, "", email, hasProfile ? "BLOCKED" : "NEW");
    }

    public Registration submit(String uid, Map<String, Object> body) {
        String email = googleEmail(uid);
        if (body == null || !body.keySet().equals(Set.of("gameName"))
                || !(body.get("gameName") instanceof String name) || name.trim().isEmpty()
                || name.trim().length() > 100 || name.chars().anyMatch(Character::isISOControl))
            throw new InvalidRequestException();
        String gameName = ((String) body.get("gameName")).trim();
        com.google.cloud.firestore.DocumentReference ref = db.collection("registrations").document(uid);
        return AdminFirestore.await(db.runTransaction(tx -> {
            com.google.cloud.firestore.DocumentSnapshot user = tx.get(db.collection("users").document(uid)).get();
            com.google.cloud.firestore.DocumentSnapshot existing = tx.get(ref).get();
            // Existing, disabled and provisioning profiles must never re-register to regain access.
            if (user.exists()) throw new ConflictException();
            if (existing.exists()) return read(existing); // Idempotent submission, including rejected requests.
            tx.create(ref, Map.of("uid", uid, "gameName", gameName, "email", email,
                    "status", "PENDING", "createdAt", FieldValue.serverTimestamp()));
            return new Registration(uid, gameName, email, "PENDING");
        }));
    }

    public List<Registration> pending(UserProfile actor) {
        AdminAccess.require(actor);
        return AdminFirestore.await(db.collection("registrations").whereEqualTo("status", "PENDING")
                .limit(100).get()).getDocuments().stream().map(RegistrationService::read).toList();
    }

    public void reject(UserProfile actor, String uid) {
        AdminAccess.require(actor); AdminRequests.uid(uid);
        com.google.cloud.firestore.DocumentReference ref = db.collection("registrations").document(uid);
        AdminFirestore.await(db.runTransaction(tx -> {
            com.google.cloud.firestore.DocumentSnapshot doc = tx.get(ref).get();
            if (!doc.exists()) throw new ResourceNotFoundException();
            if ("REJECTED".equals(doc.getString("status"))) return null;
            if (!"PENDING".equals(doc.getString("status"))) throw new ConflictException();
            tx.update(ref, Map.of("status", "REJECTED", "reviewedBy", actor.uid(), "updatedAt", FieldValue.serverTimestamp()));
            return null;
        }));
    }

    public UserProfile approve(UserProfile actor, String uid, Map<String, Object> body) {
        AdminAccess.require(actor); AdminRequests.uid(uid);
        if (body == null || !body.keySet().equals(Set.of("username", "memberId"))
                || !(body.get("username") instanceof String raw) || !(body.get("memberId") instanceof String member))
            throw new InvalidRequestException();
        String username = ((String) body.get("username")).trim().toLowerCase(Locale.ROOT);
        if (!username.matches("[a-z0-9._-]{3,50}")
                || !com.burapa.guildseedfinder.common.firebase.DocumentIds.usable(username)) throw new InvalidRequestException();
        String memberId = AdminRequests.memberId((String) body.get("memberId"));
        googleEmail(uid); // Account must still exist, be enabled and have Google linked.
        com.google.cloud.firestore.DocumentReference ref = db.collection("registrations").document(uid);
        com.google.cloud.firestore.DocumentReference userRef = db.collection("users").document(uid);
        com.google.cloud.firestore.DocumentReference indexRef = db.collection("usernames").document(username);
        return AdminFirestore.await(db.runTransaction(tx -> {
            com.google.cloud.firestore.DocumentSnapshot request = tx.get(ref).get();
            com.google.cloud.firestore.DocumentSnapshot user = tx.get(userRef).get();
            com.google.cloud.firestore.DocumentSnapshot index = tx.get(indexRef).get();
            com.google.cloud.firestore.DocumentSnapshot memberDoc = tx.get(db.collection("members").document(memberId)).get();
            com.google.cloud.firestore.QuerySnapshot existingUsers = tx.get(db.collection("users")).get();
            if (!request.exists()) throw new ResourceNotFoundException();
            // Lost approval responses can be retried only for the exact approved mapping.
            if ("APPROVED".equals(request.getString("status")) && user.exists()
                    && username.equals(user.getString("username")) && memberId.equals(user.getString("memberId"))
                    && "MEMBER".equals(user.getString("role")) && Boolean.TRUE.equals(user.getBoolean("active")))
                return new UserProfile(uid, username, UserRole.MEMBER, memberId, true);
            if (!"PENDING".equals(request.getString("status")) || user.exists() || index.exists()) throw new ConflictException();
            if (!memberDoc.exists() || !Boolean.TRUE.equals(memberDoc.getBoolean("active"))) throw new InvalidRequestException();
            for (com.google.cloud.firestore.QueryDocumentSnapshot other : existingUsers.getDocuments()) {
                String otherName = other.getString("username");
                // A second account must not gain access to an already claimed member's inventory.
                if (memberId.equals(other.getString("memberId")) || (otherName != null
                        && username.equals(otherName.trim().toLowerCase(Locale.ROOT)))) throw new ConflictException();
            }
            java.util.Map<String,Object> values = Map.<String, Object>of("uid", uid, "username", username, "role", "MEMBER",
                    "memberId", memberId, "active", true, "createdAt", FieldValue.serverTimestamp());
            tx.create(userRef, values);
            tx.create(indexRef, Map.of("uid", uid, "username", username, "role", "MEMBER", "memberId", memberId,
                    "state", "ACTIVE", "createdAt", FieldValue.serverTimestamp()));
            tx.update(ref, Map.of("status", "APPROVED", "reviewedBy", actor.uid(), "updatedAt", FieldValue.serverTimestamp()));
            return new UserProfile(uid, username, UserRole.MEMBER, memberId, true);
        }));
    }

    private String googleEmail(String uid) {
        AdminRequests.uid(uid);
        try {
            com.google.firebase.auth.UserRecord user = auth.getUser(uid);
            if (user.isDisabled()) throw new AccessDeniedException("Account disabled");
            return Arrays.stream(user.getProviderData()).filter(provider -> "google.com".equals(provider.getProviderId()))
                    .map(provider -> provider.getEmail()).filter(Objects::nonNull).findFirst()
                    .orElseThrow(() -> new AccessDeniedException("Google account required"));
        } catch (FirebaseAuthException error) {
            if (error.getAuthErrorCode() == com.google.firebase.auth.AuthErrorCode.USER_NOT_FOUND)
                throw new AccessDeniedException("Account unavailable");
            throw new DataUnavailableException();
        }
    }

    private static Registration read(DocumentSnapshot doc) {
        return new Registration(doc.getId(), doc.getString("gameName"), doc.getString("email"), doc.getString("status"));
    }
}
