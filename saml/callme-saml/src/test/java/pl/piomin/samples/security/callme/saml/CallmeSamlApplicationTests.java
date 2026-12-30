package pl.piomin.samples.security.callme.saml;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.saml2.core.Saml2ErrorCodes;
import org.springframework.security.saml2.provider.service.authentication.Saml2AuthenticationException;
import org.springframework.security.web.WebAttributes;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.HtmlUtils;
import pl.piomin.samples.security.callme.saml.TestIdentityProvider.AuthnRequest;
import pl.piomin.samples.security.callme.saml.TestIdentityProvider.ResponseBuilder;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Goes through the whole SP-initiated login with the real filter chain and signature validation.
 * Only the identity provider is replaced: {@link TestIdentityProvider} answers instead of Keycloak.
 */
@SpringBootTest(properties = "spring.security.saml2.relyingparty.registration.keycloak"
        + ".assertingparty.metadata-uri=classpath:idp/test-idp-metadata.xml")
class CallmeSamlApplicationTests {

    // must match the clientId of the SAML client in saml/config/realm-export.json (host aside)
    private static final String SP_ENTITY_ID = "http://localhost/saml2/service-provider-metadata/keycloak";
    private static final String ACS_URL = "http://localhost/login/saml2/sso/keycloak";
    private static final Pattern SAML_REQUEST = Pattern.compile("name=\"SAMLRequest\"[^>]* value=\"([^\"]+)\"");

    @Autowired
    private WebApplicationContext context;

    private final TestIdentityProvider idp = new TestIdentityProvider();
    private final MockHttpSession session = new MockHttpSession();
    private MockMvc mvc;

    CallmeSamlApplicationTests() throws Exception {
    }

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void shouldSendSignedAuthnRequestToIdentityProvider() throws Exception {
        AuthnRequest request = startLogin();

        assertThat(request.issuer()).isEqualTo(SP_ENTITY_ID);
        assertThat(request.acsUrl()).isEqualTo(ACS_URL);
        assertThat(request.destination()).isEqualTo(TestIdentityProvider.SSO_URL);
        assertThat(request.signed()).isTrue();
    }

    @Test
    void shouldExposeServiceProviderMetadataWithoutLogin() throws Exception {
        mvc.perform(get("/saml2/metadata/keycloak"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("entityID=\"" + SP_ENTITY_ID + "\"")))
                .andExpect(content().string(containsString("Location=\"" + ACS_URL + "\"")));
    }

    @Test
    void shouldShowUserAttributesAfterLogin() throws Exception {
        login(idp.responseTo(startLogin()).member("/admins"))
                .andExpect(authenticated().withUsername("piotr"));

        mvc.perform(get("/").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<span>piotr</span>")))
                .andExpect(content().string(containsString("piotr@example.com")))
                .andExpect(content().string(containsString("/admins")));
    }

    @Test
    void shouldAllowAdminsToCallBothGreetings() throws Exception {
        login(idp.responseTo(startLogin()).member("/admins")).andExpect(authenticated());

        mvc.perform(get("/greetings/user").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string("I'm SAML user!"));
        mvc.perform(get("/greetings/admin").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string("I'm SAML admin!"));
    }

    @Test
    void shouldForbidAdminGreetingForOtherGroups() throws Exception {
        login(idp.responseTo(startLogin()).member("/devs")).andExpect(authenticated());

        mvc.perform(get("/greetings/user").session(session)).andExpect(status().isOk());
        mvc.perform(get("/greetings/admin").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void shouldTreatUserWithoutGroupsAsRegularUser() throws Exception {
        login(idp.responseTo(startLogin()).member()).andExpect(authenticated());

        mvc.perform(get("/greetings/user").session(session)).andExpect(status().isOk());
        mvc.perform(get("/greetings/admin").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void shouldRejectResponseWithoutMemberAttribute() throws Exception {
        assertLoginRejected(idp.responseTo(startLogin()),
                Saml2ErrorCodes.INTERNAL_VALIDATION_ERROR);
    }

    @Test
    void shouldRejectResponseSignedByUntrustedKey() throws Exception {
        assertLoginRejected(idp.responseTo(startLogin()).member("/admins").signedByUntrustedKey(),
                Saml2ErrorCodes.INVALID_SIGNATURE);
    }

    @Test
    void shouldRejectResponseModifiedAfterSigning() throws Exception {
        assertLoginRejected(idp.responseTo(startLogin()).member("/devs").tamper("/devs", "/admins"),
                Saml2ErrorCodes.INVALID_SIGNATURE);
    }

    @Test
    void shouldRejectExpiredAssertion() throws Exception {
        assertLoginRejected(idp.responseTo(startLogin()).member("/admins").expired(),
                Saml2ErrorCodes.INVALID_ASSERTION);
    }

    @Test
    void shouldRejectAssertionForOtherAudience() throws Exception {
        assertLoginRejected(idp.responseTo(startLogin()).member("/admins").audience("http://other-service"),
                Saml2ErrorCodes.INVALID_ASSERTION);
    }

    @Test
    void shouldRejectResponseToUnknownRequest() throws Exception {
        assertLoginRejected(idp.responseTo(startLogin()).member("/admins").inResponseTo("unknown-request"),
                Saml2ErrorCodes.INTERNAL_VALIDATION_ERROR);
    }

    /** Opens a protected page and follows the redirect up to the form posted to the identity provider. */
    private AuthnRequest startLogin() throws Exception {
        MvcResult protectedPage = mvc.perform(get("/").accept("text/html").session(session))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        String form = mvc.perform(get(protectedPage.getResponse().getRedirectedUrl()).session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Matcher samlRequest = SAML_REQUEST.matcher(form);
        assertThat(samlRequest.find()).as("SAMLRequest in %s", form).isTrue();
        return AuthnRequest.decode(HtmlUtils.htmlUnescape(samlRequest.group(1)));
    }

    private ResultActions login(ResponseBuilder response) throws Exception {
        return mvc.perform(post("/login/saml2/sso/keycloak")
                .session(session)
                .param("SAMLResponse", response.encode()));
    }

    private void assertLoginRejected(ResponseBuilder response, String errorCode) throws Exception {
        login(response)
                .andExpect(redirectedUrl("/login?error"))
                .andExpect(unauthenticated());
        assertThat(session.getAttribute(WebAttributes.AUTHENTICATION_EXCEPTION))
                .isInstanceOfSatisfying(Saml2AuthenticationException.class,
                        e -> assertThat(e.getSaml2Error().getErrorCode()).isEqualTo(errorCode));
        mvc.perform(get("/greetings/user").session(session)).andExpect(status().is3xxRedirection());
    }

}
