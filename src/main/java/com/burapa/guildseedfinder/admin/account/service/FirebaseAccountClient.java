package com.burapa.guildseedfinder.admin.account.service;

import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.google.firebase.auth.AuthErrorCode;
import com.google.firebase.ErrorCode;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.UserRecord;
import org.springframework.stereotype.Component;

@Component
public class FirebaseAccountClient {
    private final FirebaseAuth auth;

    /**
     * รับ FirebaseAuth ที่ใช้จัดการผู้ใช้
     *
     * @param auth ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้
     */
    public FirebaseAccountClient(FirebaseAuth auth) { this.auth = auth; }

    /**
     * สร้างผู้ใช้ใน Firebase Auth แบบ disabled ถ้ามีอยู่แล้วต้องมีอีเมลตรงกัน
     *
     * @param pending ข้อมูลบัญชีที่กำลังสร้าง ที่ส่งเข้าเมธอด
     * @param password ค่า password ชนิด String ที่เมธอดรับมา
     */
    public void ensureUser(PendingAccount pending, String password) {
        try {
            try {
                requireMatchingEmail(auth.getUser(pending.uid()), pending);
                return;
            } catch (FirebaseAuthException exception) {
                if (exception.getAuthErrorCode() != AuthErrorCode.USER_NOT_FOUND) throw exception;
            }
            try {
                auth.createUser(new UserRecord.CreateRequest().setUid(pending.uid())
                        .setEmail(pending.internalEmail()).setPassword(password).setDisabled(true));
            } catch (FirebaseAuthException exception) {
                if (exception.getAuthErrorCode() != AuthErrorCode.UID_ALREADY_EXISTS
                        && exception.getAuthErrorCode() != AuthErrorCode.EMAIL_ALREADY_EXISTS) throw exception;
                // A concurrent retry can have created this UID. Never attach an unrelated Auth user.
                try { requireMatchingEmail(auth.getUser(pending.uid()), pending); }
                catch (FirebaseAuthException lookup) {
                    if (lookup.getAuthErrorCode() == AuthErrorCode.USER_NOT_FOUND) throw new ConflictException();
                    throw lookup;
                }
            }
        } catch (FirebaseAuthException exception) {
            throw mapped(exception);
        } catch (IllegalArgumentException exception) {
            throw new InvalidRequestException();
        }
    }

    /**
     * เปิดใช้งานผู้ใช้ใน Firebase Auth (disabled=false)
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     */
    public void enable(String uid) {
        try { auth.updateUser(new UserRecord.UpdateRequest(uid).setDisabled(false)); }
        catch (FirebaseAuthException exception) { throw mapped(exception); }
    }

    /**
     * ตั้งรหัสผ่านใหม่ แล้วเพิกถอน refresh token ของผู้ใช้
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @param password ค่า password ชนิด String ที่เมธอดรับมา
     */
    public void resetPassword(String uid, String password) {
        try {
            auth.updateUser(new UserRecord.UpdateRequest(uid).setPassword(password));
            // Invalidate refresh tokens so an old session cannot keep renewing after the password change.
            // Already issued ID tokens still live until they expire (at most one hour).
            auth.revokeRefreshTokens(uid);
        }
        catch (FirebaseAuthException exception) { throw mapped(exception); }
        catch (IllegalArgumentException exception) { throw new InvalidRequestException(); }
    }

    /**
     * ตรวจว่าอีเมลของผู้ใช้ใน Firebase ตรงกับบัญชีที่รอสร้าง ถ้าไม่ตรงโยน Conflict
     *
     * @param user ค่า user ชนิด UserRecord ที่เมธอดรับมา
     * @param pending ข้อมูลบัญชีที่กำลังสร้าง ที่ส่งเข้าเมธอด
     */
    private static void requireMatchingEmail(UserRecord user, PendingAccount pending) {
        if (!pending.internalEmail().equals(user.getEmail())) throw new ConflictException();
    }

    /**
     * แปลง FirebaseAuthException เป็น exception ของระบบโดยไม่เปิดเผยรายละเอียดจาก SDK
     *
     * @param exception ข้อผิดพลาดที่ต้องจัดการ
     * @return ค่าชนิด RuntimeException
     */
    private static RuntimeException mapped(FirebaseAuthException exception) {
        if (exception.getErrorCode() == ErrorCode.INVALID_ARGUMENT) return new InvalidRequestException();
        if (exception.getAuthErrorCode() == AuthErrorCode.EMAIL_ALREADY_EXISTS
                || exception.getAuthErrorCode() == AuthErrorCode.UID_ALREADY_EXISTS) return new ConflictException();
        if (exception.getAuthErrorCode() == AuthErrorCode.USER_NOT_FOUND) return new ResourceNotFoundException();
        return new DataUnavailableException(); // Never propagate SDK exception messages or request payloads.
    }
}
