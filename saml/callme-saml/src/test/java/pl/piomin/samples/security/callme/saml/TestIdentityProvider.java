package pl.piomin.samples.security.callme.saml;

import org.springframework.core.io.ClassPathResource;
import org.springframework.security.converter.RsaKeyConverters;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.crypto.dsig.CanonicalizationMethod;
import javax.xml.crypto.dsig.DigestMethod;
import javax.xml.crypto.dsig.SignatureMethod;
import javax.xml.crypto.dsig.Transform;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMSignContext;
import javax.xml.crypto.dsig.spec.C14NMethodParameterSpec;
import javax.xml.crypto.dsig.spec.TransformParameterSpec;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Minimal SAML 2.0 identity provider. It issues responses shaped like the ones sent by Keycloak,
 * signed with the key whose certificate is published in {@code idp/test-idp-metadata.xml}.
 */
class TestIdentityProvider {

    static final String ENTITY_ID = "https://idp.test/realms/spring-boot-keycloak";
    static final String SSO_URL = ENTITY_ID + "/protocol/saml";

    private final PrivateKey trustedKey;

    TestIdentityProvider() throws Exception {
        try (InputStream key = new ClassPathResource("idp/test-idp.key").getInputStream()) {
            trustedKey = RsaKeyConverters.pkcs8().convert(key);
        }
    }

    /** A valid answer to the given request; tests change single properties of it. */
    ResponseBuilder responseTo(AuthnRequest request) {
        return new ResponseBuilder(request);
    }

    static Document parse(byte[] xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }

    record AuthnRequest(String id, String issuer, String destination, String acsUrl, boolean signed) {

        static AuthnRequest decode(String samlRequest) throws Exception {
            Element root = parse(Base64.getDecoder().decode(samlRequest)).getDocumentElement();
            return new AuthnRequest(
                    root.getAttribute("ID"),
                    root.getElementsByTagNameNS("urn:oasis:names:tc:SAML:2.0:assertion", "Issuer")
                            .item(0).getTextContent(),
                    root.getAttribute("Destination"),
                    root.getAttribute("AssertionConsumerServiceURL"),
                    root.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#", "Signature")
                            .getLength() == 1);
        }
    }

    class ResponseBuilder {

        private final AuthnRequest request;
        private PrivateKey key = trustedKey;
        private String inResponseTo;
        private String audience;
        private Instant notOnOrAfter = Instant.now().plusSeconds(300);
        private List<String> member;
        private String tamperFrom;
        private String tamperTo;

        ResponseBuilder(AuthnRequest request) {
            this.request = request;
            this.inResponseTo = request.id();
            this.audience = request.issuer();
        }

        /** Values of the "member" attribute. If never called, the attribute is not sent at all. */
        ResponseBuilder member(String... groups) {
            this.member = List.of(groups);
            return this;
        }

        ResponseBuilder inResponseTo(String id) {
            this.inResponseTo = id;
            return this;
        }

        ResponseBuilder audience(String audience) {
            this.audience = audience;
            return this;
        }

        ResponseBuilder expired() {
            // well past the 5 minutes of clock skew accepted by Spring Security
            this.notOnOrAfter = Instant.now().minusSeconds(3600);
            return this;
        }

        ResponseBuilder signedByUntrustedKey() throws Exception {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            this.key = generator.generateKeyPair().getPrivate();
            return this;
        }

        /** Replaces the text after the response has been signed. */
        ResponseBuilder tamper(String from, String to) {
            this.tamperFrom = from;
            this.tamperTo = to;
            return this;
        }

        /** Returns the value of the SAMLResponse form parameter. */
        String encode() throws Exception {
            String xml = sign(xml());
            if (tamperFrom != null) {
                if (!xml.contains(tamperFrom)) {
                    throw new IllegalStateException("Nothing to tamper with: " + tamperFrom);
                }
                xml = xml.replace(tamperFrom, tamperTo);
            }
            return Base64.getEncoder().encodeToString(xml.getBytes(StandardCharsets.UTF_8));
        }

        private String xml() {
            Instant notBefore = notOnOrAfter.minusSeconds(600);
            return """
                    <samlp:Response xmlns:samlp="urn:oasis:names:tc:SAML:2.0:protocol" \
                    xmlns:saml="urn:oasis:names:tc:SAML:2.0:assertion" \
                    xmlns:xs="http://www.w3.org/2001/XMLSchema" \
                    xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" \
                    ID="%1$s" Version="2.0" IssueInstant="%2$s" Destination="%3$s" InResponseTo="%4$s">\
                    <saml:Issuer>%5$s</saml:Issuer>\
                    <samlp:Status><samlp:StatusCode Value="urn:oasis:names:tc:SAML:2.0:status:Success"/></samlp:Status>\
                    <saml:Assertion ID="%6$s" Version="2.0" IssueInstant="%2$s">\
                    <saml:Issuer>%5$s</saml:Issuer>\
                    <saml:Subject><saml:NameID>piotr</saml:NameID>\
                    <saml:SubjectConfirmation Method="urn:oasis:names:tc:SAML:2.0:cm:bearer">\
                    <saml:SubjectConfirmationData InResponseTo="%4$s" NotOnOrAfter="%7$s" Recipient="%3$s"/>\
                    </saml:SubjectConfirmation></saml:Subject>\
                    <saml:Conditions NotBefore="%8$s" NotOnOrAfter="%7$s">\
                    <saml:AudienceRestriction><saml:Audience>%9$s</saml:Audience></saml:AudienceRestriction>\
                    </saml:Conditions>\
                    <saml:AuthnStatement AuthnInstant="%2$s" SessionIndex="session-1"><saml:AuthnContext>\
                    <saml:AuthnContextClassRef>urn:oasis:names:tc:SAML:2.0:ac:classes:unspecified</saml:AuthnContextClassRef>\
                    </saml:AuthnContext></saml:AuthnStatement>\
                    <saml:AttributeStatement>%10$s%11$s</saml:AttributeStatement>\
                    </saml:Assertion></samlp:Response>""".formatted(
                    "R" + UUID.randomUUID(), Instant.now(), request.acsUrl(), inResponseTo, ENTITY_ID,
                    "A" + UUID.randomUUID(), notOnOrAfter, notBefore, audience,
                    attribute("urn:oid:1.2.840.113549.1.9.1", List.of("piotr@example.com")),
                    member == null ? "" : attribute("member", member));
        }

        private String attribute(String name, List<String> values) {
            StringBuilder xml = new StringBuilder("<saml:Attribute Name=\"" + name + "\">");
            values.forEach(value -> xml.append("<saml:AttributeValue xsi:type=\"xs:string\">")
                    .append(value).append("</saml:AttributeValue>"));
            return xml.append("</saml:Attribute>").toString();
        }

        private String sign(String xml) throws Exception {
            Document document = parse(xml.getBytes(StandardCharsets.UTF_8));
            Element response = document.getDocumentElement();
            response.setIdAttribute("ID", true);

            XMLSignatureFactory factory = XMLSignatureFactory.getInstance("DOM");
            var reference = factory.newReference("#" + response.getAttribute("ID"),
                    factory.newDigestMethod(DigestMethod.SHA256, null),
                    List.of(factory.newTransform(Transform.ENVELOPED, (TransformParameterSpec) null),
                            factory.newTransform(CanonicalizationMethod.EXCLUSIVE, (TransformParameterSpec) null)),
                    null, null);
            var signedInfo = factory.newSignedInfo(
                    factory.newCanonicalizationMethod(CanonicalizationMethod.EXCLUSIVE, (C14NMethodParameterSpec) null),
                    factory.newSignatureMethod(SignatureMethod.RSA_SHA256, null),
                    List.of(reference));

            // the SAML schema requires the signature right after the issuer
            Node afterIssuer = response.getFirstChild().getNextSibling();
            DOMSignContext context = new DOMSignContext(key, response, afterIssuer);
            context.setDefaultNamespacePrefix("ds");
            factory.newXMLSignature(signedInfo, null).sign(context);

            StringWriter writer = new StringWriter();
            TransformerFactory.newInstance().newTransformer()
                    .transform(new DOMSource(document), new StreamResult(writer));
            return writer.toString();
        }
    }
}
