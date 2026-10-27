package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.UserProfile;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class AdminAccountService {
    private final AdminAccountDao accounts;
    private final FirebaseAccountClient firebase;

    public AdminAccountService(AdminAccountDao accounts, FirebaseAccountClient firebase) {
        this.accounts = accounts;
        this.firebase = firebase;
    }

    public UserProfile create(UserProfile actor, Map<String, Object> body) {
        AdminAccess.require(actor);
        var request = AdminRequests.accountCreate(body);
        var pending = accounts.reserve(request);
        firebase.ensureUser(pending, request.temporaryPassword());
        accounts.prepare(pending);
        firebase.enable(pending.uid());
        return accounts.activate(pending);
    }

    public UserProfile patch(UserProfile actor, String uid, Map<String, Object> body) {
        AdminAccess.require(actor);
        return accounts.patch(AdminRequests.uid(uid), AdminRequests.accountPatch(body));
    }

    public void resetPassword(UserProfile actor, String uid, Map<String, Object> body) {
        AdminAccess.require(actor);
        String validatedUid = AdminRequests.uid(uid);
        String password = AdminRequests.resetPassword(body);
        accounts.get(validatedUid); // Refuse password changes to Auth users unmanaged by this application.
        firebase.resetPassword(validatedUid, password);
    }
}
