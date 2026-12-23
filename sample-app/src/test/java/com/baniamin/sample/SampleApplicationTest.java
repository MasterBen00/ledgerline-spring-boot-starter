package com.baniamin.sample;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import com.baniamin.ledgerline.Ledgerline.*;
import com.baniamin.ledgerline.LedgerlineClient;
import com.baniamin.ledgerline.LedgerlineEvent;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class SampleApplicationTest {
    @MockitoBean LedgerlineClient ledgerline;
    @Autowired MockMvc mvc;
    @Autowired ApplicationEventPublisher events;

    @Test
    void closesAccessWhenTheSubscriptionIsNoLongerPaid() throws Exception {
        var now = Instant.now();
        var price = new Price("price_1", "prod_1", "Starter", "USD", 1900, "month", "flat", 1, 0, 0, true, now);
        when(ledgerline.prices()).thenReturn(List.of(price));
        when(ledgerline.createCustomer(any(), any(), any())).thenReturn(new Customer("cus_9", "<b>Kite</b>", "a@b.example", "USD", "ok", 0, now));
        when(ledgerline.customer("cus_9")).thenReturn(new Customer("cus_9", "<b>Kite</b>", "a@b.example", "USD", "ok", 0, now));
        when(ledgerline.subscriptions("cus_9")).thenReturn(List.of(subscription(price, "active")));
        mvc.perform(post("/signup").param("name", "Kite").param("email", "a@b.example")).andExpect(redirectedUrl("/"));
        assertThat(page()).contains("&lt;b&gt;Kite", "Starter", "<td>Open</td>").doesNotContain("<b>Kite");

        when(ledgerline.subscriptions("cus_9")).thenReturn(List.of(subscription(price, "unpaid")));
        events.publishEvent(new LedgerlineEvent("evt_1", "subscription.unpaid", now, "sub_1", "cus_9", ""));
        assertThat(page()).contains("<td>Closed</td>");
    }

    private String page() throws Exception { return mvc.perform(get("/")).andReturn().getResponse().getContentAsString(); }

    private static Subscription subscription(Price price, String status) {
        return new Subscription("sub_1", "cus_9", "Kite", price, 1, status, null, 0, 1900, Instant.now(), Instant.now(), false, null, Instant.now());
    }
}
