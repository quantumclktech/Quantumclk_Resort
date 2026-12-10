package com.quantumclk.erp.guest.identity;

import java.util.Optional;
import java.util.UUID;

/**
 * What guest-service needs from Auth0 for members (2.0-I6a, D-378, D-380): accounts in the WhatsApp-code connection
 * "sms", keyed by mobile number. The real implementation is {@link Auth0GuestIdentity}; tests use a fake. Every method
 * may throw {@link Unavailable} when Auth0 can't be reached or refuses the service call.
 */
public interface GuestIdentity {

    /** An Auth0 account: its user id ("sms|…") and the guest_id we stored on it earlier (null if none yet). */
    record Account(String subject, UUID guestId) { }

    /** A member's data for Auth0: the mobile signs in, the email is kept for Google linking (D-164, Q-201). */
    record Member(String mobileE164, String email, String firstName, String lastName, UUID guestId, String membershipId) { }

    /** The account for this mobile number in the "sms" connection, if any. */
    Optional<Account> findByPhone(String mobileE164);

    /** Creates the account (no password: the member signs in with a WhatsApp code); returns its Auth0 user id. */
    String create(Member member);

    /** Brings an existing account up to date: email, names, guest_id, member_email, membership_id. */
    void update(String subject, Member member);

    class Unavailable extends RuntimeException {
        public Unavailable(String message, Throwable cause) { super(message, cause); }
    }
}
