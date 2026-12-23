# Ledgerline for Spring Boot

[![](https://jitpack.io/v/MasterBen00/ledgerline-spring-boot-starter.svg)](https://jitpack.io/#MasterBen00/ledgerline-spring-boot-starter)

Add subscription billing to a Spring Boot app with two settings: an API client and webhooks that are checked for you. It works with [Ledgerline](https://billing.baniamin.com), a billing service that is always in test mode, so no real money moves.

- Requests are repeated safely when the connection fails, so nothing is charged twice.
- Only webhooks with a valid, recent signature reach your code.
- A sample app shows it all working. [Try it](#try-the-sample-app) in a few minutes.

It needs Java 17 or newer and Spring Boot 4.2. The API itself is described in the [API documentation](https://ledgerline.itsbaniamin.workers.dev/docs).

## Add it to your app

With Maven, add the JitPack repository and the library to `pom.xml`:

```xml
<repositories>
  <repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
  </repository>
</repositories>
```

```xml
<dependency>
  <groupId>com.github.MasterBen00</groupId>
  <artifactId>ledgerline-spring-boot-starter</artifactId>
  <version>v0.1.0</version>
</dependency>
```

With Gradle:

```groovy
repositories {
    mavenCentral()
    maven { url 'https://jitpack.io' }
}
dependencies {
    implementation 'com.github.MasterBen00:ledgerline-spring-boot-starter:v0.1.0'
}
```

Receiving webhooks also needs `spring-boot-starter-webmvc`, which a web app already has.

Create a key under **Developers** in Ledgerline and set it as an environment variable, so it never ends up in Git:

```
LEDGERLINE_API_KEY=sk_test_...
```

## Start a subscription

```java
package com.example.demo;

import com.baniamin.ledgerline.Ledgerline.NewSubscription;
import com.baniamin.ledgerline.Ledgerline.Subscription;
import com.baniamin.ledgerline.LedgerlineClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SignupController {
    private final LedgerlineClient ledgerline;

    SignupController(LedgerlineClient ledgerline) { this.ledgerline = ledgerline; }

    @PostMapping("/signup")
    Subscription signUp(@RequestParam String name, @RequestParam String email, @RequestParam String priceId) {
        var customer = ledgerline.createCustomer(name, email, "USD");
        return ledgerline.createSubscription(new NewSubscription(customer.id(), priceId));
    }
}
```

The price ids are on the Plans page and in `ledgerline.prices()`. Money is a whole number of cents or poisha.

A request that gets no answer is tried twice more with the same `Idempotency-Key`, so nothing happens twice. If your app may restart in between, give the request a key of your own: `ledgerline.withIdempotencyKey("signup-" + userId).createCustomer(...)`. A refusal is a `LedgerlineException` with a `code()` to decide on.

## Receive webhooks

```java
package com.example.demo;

import com.baniamin.ledgerline.LedgerlineClient;
import com.baniamin.ledgerline.LedgerlineEvent;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
class BillingListener {
    private final LedgerlineClient ledgerline;

    BillingListener(LedgerlineClient ledgerline) { this.ledgerline = ledgerline; }

    @EventListener
    void on(LedgerlineEvent event) {
        if (!event.type().startsWith("subscription.")) return;
        var subscription = ledgerline.subscription(event.objectId());
        LoggerFactory.getLogger(getClass()).info("{} may use the product: {}", subscription.customerName(), subscription.grantsAccess());
    }
}
```

1. Ledgerline can only reach a public https address. While developing, a tunnel gives you one, such as `cloudflared tunnel --url http://localhost:8080`.
2. On the Webhooks page, add that address followed by `/webhooks/ledgerline`.
3. Set the signing secret it shows you and restart your app:

```
LEDGERLINE_WEBHOOK_SECRET=whsec_...
```

Only webhooks with a valid, recent signature reach your listener. If the listener throws, Ledgerline sends the event again later. An event can arrive twice or out of order, so read the current record as above, or remember each `event.id()`.

With Spring Security, allow POST to `/webhooks/ledgerline` without signing in and turn off CSRF protection for that address. The signature does that job.

## Settings

| Setting | Default | |
| --- | --- | --- |
| `ledgerline.api-key` | | Required. |
| `ledgerline.webhook-secret` | | Webhooks are received once this is set. |
| `ledgerline.webhook-path` | `/webhooks/ledgerline` | |
| `ledgerline.base-url` | `https://ledgerline.itsbaniamin.workers.dev` | |
| `ledgerline.timeout` | `10s` | For one try. |

## Try the sample app

The sample is a small product that sells a subscription. It shows who has signed up, what they pay for and whether they still have access.

You need Java 17 or newer. Maven is downloaded the first time.

### 1. Get an API key

1. Open [Ledgerline](https://billing.baniamin.com) and start a demo. You do not need an account, but a demo and its keys are deleted after a day. Create an account to keep them.
2. Go to **Developers**, choose **Create key** and copy it. It is only shown once.

### 2. Start the app

Run these in this folder.

Windows (PowerShell):

```powershell
$env:LEDGERLINE_API_KEY = "sk_test_your_key"
.\mvnw.cmd install -DskipTests
.\mvnw.cmd -f sample-app/pom.xml spring-boot:run
```

macOS or Linux:

```sh
export LEDGERLINE_API_KEY=sk_test_your_key
./mvnw install -DskipTests
./mvnw -f sample-app/pom.xml spring-boot:run
```

Open http://localhost:8080. Press `Ctrl+C` in the terminal to stop it.

### 3. Sign up a customer

1. Enter a company name and an email address, then choose **Sign up**. No email is sent, so a made-up address is fine.
2. The company appears with the status `active` and its access **Open**. Its subscription is for the first fixed or per-seat USD plan in your workspace.
3. In Ledgerline, open **Customers**. The same company is there with a paid invoice.
4. Back in the sample, choose **Manage billing**. This is the page your own customers would use to change plan, pay or cancel.

### 4. See access close by itself (optional)

This needs webhooks, which can only reach a public https address. A tunnel gives your computer one for as long as it runs. While it is open, anyone with the address can reach the sample.

1. Install `cloudflared` (on Windows: `winget install Cloudflare.cloudflared`), then run this in a second terminal and copy the `https://….trycloudflare.com` address it prints:

   ```sh
   cloudflared tunnel --url http://localhost:8080
   ```

2. In Ledgerline, open **Webhooks**, choose **Add webhook** and enter that address followed by `/webhooks/ledgerline`. Copy the signing secret.
3. Stop the sample, set the secret and start it again in the same terminal:

   ```powershell
   $env:LEDGERLINE_WEBHOOK_SECRET = "whsec_your_secret"
   .\mvnw.cmd -f sample-app/pom.xml spring-boot:run
   ```

   On macOS or Linux, use `export LEDGERLINE_WEBHOOK_SECRET=whsec_your_secret` and the start command from step 2.
4. Sign up a new company. The sample keeps its members in memory, so it forgot the earlier ones when it stopped.
5. In Ledgerline, open that customer and set the test card to **The card is declined**. Then choose **+1 month** twice, so the renewal and its retries fail.
6. Reload the sample. The status is `unpaid` and access is **Closed**.

### If something goes wrong

| What you see | What to do |
| --- | --- |
| `Set ledgerline.api-key to a key…` when starting | Set `LEDGERLINE_API_KEY` in the same terminal you start the app from. |
| `Ledgerline: This workspace no longer exists or the key is not valid.` | The demo has ended or the key was removed. Create a new key. |
| `Port 8080 was already in use` | Set `SERVER_PORT` to another number, such as `8081`, and use it in the addresses above. |
| The status does not change | Look under **Webhooks** in Ledgerline. Each delivery shows the answer it got. `401` means the signing secret is wrong. |

The sample has no sign-in and forgets everything when it stops, so do not put it online.

## Work on it

```sh
./mvnw install
./mvnw -f sample-app/pom.xml verify
```

The first command tests the library, the second the sample.

## Licence

[MIT](LICENSE)
