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
    public record Registration(String uid, String gameName, String email, String status, String username) {}
    private final Firestore db;
    private final FirebaseAuth auth;

    public RegistrationService(Firestore db, FirebaseAuth auth) { this.db = db; this.auth = auth; }

    public Registration status(String uid) {
        String email = googleEmail(uid);
        com.google.cloud.firestore.DocumentSnapshot doc = AdminFirestore.await(db.collection("registrations").document(uid).get());
        if (doc.exists()) return read(doc);
        boolean hasProfile = AdminFirestore.await(db.collection("users").document(uid).get()).exists();
        return new Registration(uid, "", email, hasProfile ? "BLOCKED" : "NEW", null);
    }

    public Registration submit(String uid, Map<String, Object> body) {
        com.google.firebase.auth.UserRecord account = googleAccount(uid);
        String email = googleEmail(account);
        if (body == null || !body.keySet().equals(Set.of("gameName", "username"))
                || !(body.get("gameName") instanceof String name) || name.trim().isEmpty()
                || name.trim().length() > 100 || name.chars().anyMatch(Character::isISOControl)
                || !(body.get("username") instanceof String))
            throw new InvalidRequestException();
        String gameName = ((String) body.get("gameName")).trim();
        String username = ((String) body.get("username")).trim().toLowerCase(Locale.ROOT);
        if (!username.matches("[a-z0-9._-]{3,50}")
                || !com.burapa.guildseedfinder.common.firebase.DocumentIds.usable(username)) throw new InvalidRequestException();
        com.google.cloud.firestore.DocumentReference ref = db.collection("registrations").document(uid);
        com.google.cloud.firestore.DocumentReference indexRef = db.collection("usernames").document(username);
        Registration registration = AdminFirestore.await(db.runTransaction(tx -> {
            com.google.cloud.firestore.DocumentSnapshot user = tx.get(db.collection("users").document(uid)).get();
            com.google.cloud.firestore.DocumentSnapshot existing = tx.get(ref).get();
            // Existing, disabled and provisioning profiles must never re-register to regain access.
            if (user.exists()) throw new ConflictException();
            if (existing.exists()) {
                Registration stored = read(existing);
                if (stored.username() != null && (!username.equals(stored.username()) || !gameName.equals(stored.gameName())))
                    throw new ConflictException();
                return stored; // Retries never reset a password or reopen a rejected request.
            }
            com.google.cloud.firestore.DocumentSnapshot index = tx.get(indexRef).get();
            com.google.cloud.firestore.QuerySnapshot users = tx.get(db.collection("users")).get();
            if (index.exists() || users.getDocuments().stream().anyMatch(other -> {
                String otherName = other.getString("username");
                return otherName != null && username.equals(otherName.trim().toLowerCase(Locale.ROOT));
            })) throw new ConflictException();
            tx.create(indexRef, Map.of("uid", uid, "username", username, "state", "REGISTRATION", "createdAt", FieldValue.serverTimestamp()));
            tx.create(ref, Map.of("uid", uid, "gameName", gameName, "email", email, "username", username,
                    "status", "SETUP", "createdAt", FieldValue.serverTimestamp()));
            return new Registration(uid, gameName, email, "SETUP", username);
        }));
        // Passwords never pass through this API. Firebase must confirm that the credential
        // was linked to this same Google UID before an admin can see/approve the request.
        if (!"SETUP".equals(registration.status()) || !passwordReady(account, username)) return registration;
        return AdminFirestore.await(db.runTransaction(tx -> {
            com.google.cloud.firestore.DocumentSnapshot user = tx.get(db.collection("users").document(uid)).get();
            com.google.cloud.firestore.DocumentSnapshot request = tx.get(ref).get();
            com.google.cloud.firestore.DocumentSnapshot index = tx.get(indexRef).get();
            if (user.exists() || !request.exists() || !username.equals(request.getString("username"))
                    || !gameName.equals(request.getString("gameName"))) throw new ConflictException();
            if (!"SETUP".equals(request.getString("status"))) return read(request);
            if (!uid.equals(index.getString("uid")) || !"REGISTRATION".equals(index.getString("state"))) throw new ConflictException();
            tx.update(ref, Map.of("status", "PENDING", "updatedAt", FieldValue.serverTimestamp()));
            return new Registration(uid, gameName, email, "PENDING", username);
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
        com.google.firebase.auth.UserRecord account = googleAccount(uid);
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
            String chosenUsername = request.getString("username");
            if (!"PENDING".equals(request.getString("status")) || user.exists()) throw new ConflictException();
            if (chosenUsername != null) {
                if (!username.equals(chosenUsername) || !passwordReady(account, username)
                        || !uid.equals(index.getString("uid")) || !"REGISTRATION".equals(index.getString("state"))) throw new ConflictException();
            } else if (index.exists()) throw new ConflictException(); // Legacy Google-only request.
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
            Map<String, Object> indexValues = Map.of("uid", uid, "username", username, "role", "MEMBER", "memberId", memberId,
                    "state", "ACTIVE", "updatedAt", FieldValue.serverTimestamp());
            if (chosenUsername != null) tx.update(indexRef, indexValues);
            else tx.create(indexRef, indexValues);
            tx.update(ref, Map.of("status", "APPROVED", "reviewedBy", actor.uid(), "updatedAt", FieldValue.serverTimestamp()));
            return new UserProfile(uid, username, UserRole.MEMBER, memberId, true);
        }));
    }

    private String googleEmail(String uid) {
        return googleEmail(googleAccount(uid));
    }

    private static String googleEmail(com.google.firebase.auth.UserRecord user) {
        return Arrays.stream(user.getProviderData()).filter(provider -> "google.com".equals(provider.getProviderId()))
                .map(provider -> provider.getEmail()).filter(Objects::nonNull).findFirst()
                .orElseThrow(() -> new AccessDeniedException("Google account required"));
    }

    private static boolean passwordReady(com.google.firebase.auth.UserRecord user, String username) {
        return (username + "@burapa-ed6dd.firebaseapp.com").equals(user.getEmail())
                && Arrays.stream(user.getProviderData()).anyMatch(provider -> "password".equals(provider.getProviderId()));
    }

    private com.google.firebase.auth.UserRecord googleAccount(String uid) {
        AdminRequests.uid(uid);
        try {
            com.google.firebase.auth.UserRecord user = auth.getUser(uid);
            if (user.isDisabled()) throw new AccessDeniedException("Account disabled");
            googleEmail(user);
            return user;
        } catch (FirebaseAuthException error) {
            if (error.getAuthErrorCode() == com.google.firebase.auth.AuthErrorCode.USER_NOT_FOUND)
                throw new AccessDeniedException("Account unavailable");
            throw new DataUnavailableException();
        }
    }

    private static Registration read(DocumentSnapshot doc) {
        return new Registration(doc.getId(), doc.getString("gameName"), doc.getString("email"), doc.getString("status"), doc.getString("username"));
    }
}
