package com.quantumclk.erp.guest;

import com.quantumclk.erp.guest.identity.GuestIdentity;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory Auth0 "sms" connection: accounts by mobile number, with what guest-service stored on them. */
public class FakeGuestIdentity implements GuestIdentity {

    public record Stored(String subject, Member member) { }

    public final Map<String, Stored> byPhone = new ConcurrentHashMap<>();
    public volatile boolean down;

    public void reset() {
        byPhone.clear(); down = false;
    }

    /** An account that signed up on the website with a WhatsApp code (no guest_id yet). */
    public String signedUp(String mobile) {
        String subject = "sms|" + Integer.toHexString(mobile.hashCode());
        byPhone.put(mobile, new Stored(subject, null));
        return subject;
    }

    @Override
    public Optional<Account> findByPhone(String mobileE164) {
        if (down) throw new Unavailable("down", null);
        Stored s = byPhone.get(mobileE164);
        return s == null ? Optional.empty() : Optional.of(new Account(s.subject(), s.member() == null ? null : s.member().guestId()));
    }

    @Override
    public String create(Member m) {
        if (down) throw new Unavailable("down", null);
        String subject = "sms|" + Integer.toHexString(m.mobileE164().hashCode());
        byPhone.put(m.mobileE164(), new Stored(subject, m));
        return subject;
    }

    @Override
    public void update(String subject, Member m) {
        if (down) throw new Unavailable("down", null);
        byPhone.put(m.mobileE164(), new Stored(subject, m));
    }
}
