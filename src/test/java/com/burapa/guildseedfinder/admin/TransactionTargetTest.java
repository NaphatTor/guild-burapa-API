package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.admin.account.service.*;
import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.member.service.*;
import com.burapa.guildseedfinder.admin.account.controller.AdminAccountController;
import com.burapa.guildseedfinder.admin.member.controller.AdminMemberController;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class TransactionTargetTest {
    /** ทดสอบกรณี rejectsMissingRemoteWrongPortsAndCredentialsBeforeConnecting */
    @Test void rejectsMissingRemoteWrongPortsAndCredentialsBeforeConnecting() {
        assertDoesNotThrow(() -> TransactionEmulatorTest.requireTarget("127.0.0.1:8083", "127.0.0.1:9098", null));
        for (String host : new String[]{null, "firestore.googleapis.com:443", "127.0.0.1:8080"})
            assertThrows(IllegalStateException.class, () -> TransactionEmulatorTest.requireTarget(host, "127.0.0.1:9098", null));
        assertThrows(IllegalStateException.class, () -> TransactionEmulatorTest.requireTarget("127.0.0.1:8083", null, null));
        assertThrows(IllegalStateException.class, () -> TransactionEmulatorTest.requireTarget("127.0.0.1:8083", "127.0.0.1:9098", "external-file"));
    }
}
