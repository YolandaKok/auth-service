package io.github.yolandakok.authservice.smoke;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Signs in to the admin UI through the real Keycloak sign-in page in a real browser and checks the shell. The browser
 * talks to the Compose stack only; the test creates its tenant through the API, as the Platform Admin does.
 */
class AdminUiSmokeTest {

    private static final Pattern KEYCLOAK_SIGN_IN = Pattern.compile(".*/realms/authservice/.*");

    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void stopBrowser() {
        if (browser != null) {
            browser.close();
        }
        if (playwright != null) {
            playwright.close();
        }
    }

    @Test
    void anUnauthenticatedVisitorIsSentToSignInAndATenantAdminSeesTheShell() {
        String email = "smoke-" + UUID.randomUUID() + "@example.test";
        String password = "Pw-" + UUID.randomUUID();
        SmokeTenants.createTenant(SmokeTokens.platformAdminToken(), email);
        SmokeTenants.makeLoginReady(email, password);

        try (Page page = browser.newPage()) {
            page.navigate(SmokeEnvironment.uiUrl());
            assertThat(page).hasURL(KEYCLOAK_SIGN_IN);

            signIn(page, email, password);

            assertThat(page.getByTestId("signed-in-user")).hasText("Smoke User · Tenant Admin");
            assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1))).hasText("Teams");
            for (String item : new String[] {"Teams", "Users", "Roles and hierarchy", "Invitations"}) {
                assertThat(page.getByRole(AriaRole.NAVIGATION, new Page.GetByRoleOptions().setName("Main"))
                        .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(item)))
                        .isVisible();
            }

            page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Users")).click();
            assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setLevel(1))).hasText("Users");

            page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Sign out")).click();
            assertThat(page).hasURL(KEYCLOAK_SIGN_IN);
        }
    }

    @Test
    void aNewTenantAdminSetsAPasswordAndNameOnTheFirstSignIn() {
        String email = "smoke-" + UUID.randomUUID() + "@example.test";
        String temporaryPassword = SmokeTenants.createTenantWithPassword(SmokeTokens.platformAdminToken(), email)
                .temporaryPassword();
        String newPassword = "Pw-" + UUID.randomUUID();

        try (Page page = browser.newPage()) {
            page.navigate(SmokeEnvironment.uiUrl());
            signIn(page, email, temporaryPassword);

            page.locator("#password-new").fill(newPassword);
            page.locator("#password-confirm").fill(newPassword);
            page.locator("button[type=submit], input[type=submit]").first().click();

            page.locator("#firstName").fill("First");
            page.locator("#lastName").fill("Admin");
            page.locator("button[type=submit], input[type=submit]").first().click();

            assertThat(page.getByTestId("signed-in-user")).hasText("First Admin · Tenant Admin");
        }
    }

    /** Keycloak asks for the email first when the realm has no identity provider, and for both at once otherwise. */
    private static void signIn(Page page, String email, String password) {
        page.locator("#username").fill(email);
        if (page.locator("#password").count() == 0) {
            page.locator("#kc-login").click();
            page.locator("#password").waitFor();
        }
        page.locator("#password").fill(password);
        page.locator("#kc-login").click();
    }
}
