package com.quantumclk.erp.lead.portal;

import com.quantumclk.erp.lead.LeadRepository;
import com.quantumclk.erp.lead.portal.PortalDtos.InquiryReceipt;
import com.quantumclk.erp.lead.portal.PortalDtos.InquiryRequest;
import com.quantumclk.erp.lead.portal.PortalDtos.MyInquiry;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Website inquiries (SOW ERP-01, ERP-04; 2.6a-L0). Reached through the gateway route {@code /api/v1/portal/inquiries/**}.
 * Security: {@code SecurityConfig#portal} (POST open, a sent token must be a valid gh-guests token; /me needs one).
 */
@RestController
@RequestMapping("/api/v1/portal/inquiries")
public class PortalInquiryController {

    private final InquiryService intake;
    private final LeadRepository leads;

    public PortalInquiryController(InquiryService intake, LeadRepository leads) {
        this.intake = intake;
        this.leads = leads;
    }

    /** Anonymous or signed-in. 201 with the reference; 400 VALIDATION_FAILED with a message per wrong field. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InquiryReceipt submit(@RequestBody InquiryRequest request, Authentication auth) {
        return intake.submit(request, guestId(auth));
    }

    /** The signed-in guest's own inquiries, newest first. Found by token subject only: no id in the path. */
    @GetMapping("/me")
    public List<MyInquiry> mine(Authentication auth) {
        String sub = guestId(auth);
        return leads.findByGuestAccountIdOrderByCreatedAtDesc(sub).stream().map(MyInquiry::of).toList();
    }

    private static String guestId(Authentication auth) {
        return auth instanceof JwtAuthenticationToken t ? t.getToken().getSubject() : null;
    }
}
