package com.baniamin.sample;

import com.baniamin.ledgerline.LedgerlineException;
import java.net.URI;
import java.util.stream.Collectors;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.HtmlUtils;

@RestController
class HomeController {
    private final Members members;

    HomeController(Members members) { this.members = members; }

    @GetMapping(path = "/", produces = "text/html;charset=UTF-8")
    String home() {
        var rows = members.all().stream().map(m -> """
                <tr><td>%s</td><td>%s</td><td>%s</td><td>%s</td>
                <td><form method="post" action="/members/%s/billing"><button>Manage billing</button></form></td></tr>"""
                .formatted(HtmlUtils.htmlEscape(m.name()), HtmlUtils.htmlEscape(m.plan()), HtmlUtils.htmlEscape(m.status()), m.access() ? "Open" : "Closed", m.customerId()))
                .collect(Collectors.joining());
        return """
                <!doctype html><html lang="en"><meta name="viewport" content="width=device-width"><title>Sample app</title>
                <style>body{font:16px/1.5 system-ui;max-width:48rem;margin:3rem auto;padding:0 1rem}td,th{text-align:left;padding:.5rem 1rem .5rem 0}input,button{font:inherit;padding:.4rem .6rem}</style>
                <h1>Sample app</h1>
                <form method="post" action="/signup"><input name="name" placeholder="Company" aria-label="Company" required maxlength="80">
                <input name="email" type="email" placeholder="Email" aria-label="Email" required> <button>Sign up</button></form>
                <table><tr><th>Company<th>Plan<th>Status<th>Access<th></tr>%s</table>""".formatted(rows);
    }

    @PostMapping("/signup")
    ResponseEntity<Void> signUp(@RequestParam String name, @RequestParam String email) {
        members.signUp(name, email);
        return to("/");
    }

    /** A real app would use the customer id of the signed-in person here, never one from the address. */
    @PostMapping("/members/{customerId}/billing")
    ResponseEntity<Void> billing(@PathVariable String customerId) {
        return to(members.portal(customerId, ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString()));
    }

    @ExceptionHandler
    ResponseEntity<String> refused(LedgerlineException error) {
        return ResponseEntity.status(502).contentType(MediaType.TEXT_PLAIN).body("Ledgerline: " + error.getMessage());
    }

    private static ResponseEntity<Void> to(String address) { return ResponseEntity.status(303).location(URI.create(address)).build(); }
}
