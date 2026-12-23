package com.baniamin.sample;

import com.baniamin.ledgerline.Ledgerline.NewSubscription;
import com.baniamin.ledgerline.LedgerlineClient;
import com.baniamin.ledgerline.LedgerlineEvent;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/** Who may use the product. Kept in memory to keep the sample short; a real app would use its database. */
@Service
class Members {
    record Member(String customerId, String name, String plan, String status, boolean access) {}

    private static final Logger log = LoggerFactory.getLogger(Members.class);
    private final Map<String, Member> members = new ConcurrentSkipListMap<>();
    private final LedgerlineClient ledgerline;

    Members(LedgerlineClient ledgerline) { this.ledgerline = ledgerline; }

    Collection<Member> all() { return members.values(); }

    void signUp(String name, String email) {
        var price = ledgerline.prices().stream().filter(p -> p.active() && p.currency().equals("USD") && !p.kind().equals("usage")).findFirst()
                .orElseThrow(() -> new IllegalStateException("Add a plan with a USD price in Ledgerline first."));
        var customer = ledgerline.createCustomer(name, email, "USD");
        ledgerline.createSubscription(new NewSubscription(customer.id(), price.id()));
        refresh(customer.id());
    }

    String portal(String customerId, String returnUrl) { return ledgerline.openPortal(customerId, returnUrl).url(); }

    /**
     * Reads the current state instead of trusting the event, so it does not matter if events arrive twice or out of
     * order. If this fails, Ledgerline sends the event again.
     */
    @EventListener
    void on(LedgerlineEvent event) {
        log.info("{} {}: {}", event.id(), event.type(), event.summary());
        if (event.customerId() != null && members.containsKey(event.customerId())) refresh(event.customerId());
    }

    private void refresh(String customerId) {
        var customer = ledgerline.customer(customerId);
        var subscriptions = ledgerline.subscriptions(customerId);
        var current = subscriptions.stream().filter(s -> s.grantsAccess()).findFirst().or(() -> subscriptions.stream().findFirst());
        members.put(customerId, new Member(customerId, customer.name(), current.map(s -> s.price().productName()).orElse("None"),
                current.map(s -> s.status()).orElse("none"), current.map(s -> s.grantsAccess()).orElse(false)));
    }
}
