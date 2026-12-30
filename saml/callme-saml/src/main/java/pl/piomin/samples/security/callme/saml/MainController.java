package pl.piomin.samples.security.callme.saml;

import org.springframework.security.saml2.provider.service.authentication.Saml2AssertionAuthentication;
import org.springframework.security.saml2.provider.service.authentication.Saml2ResponseAssertionAccessor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class MainController {

    @GetMapping("/")
    public String getPrincipal(Saml2AssertionAuthentication authentication, Model model) {
        Saml2ResponseAssertionAccessor assertion = authentication.getCredentials();
        String emailAddress = assertion.getFirstAttribute("email");
        model.addAttribute("emailAddress", emailAddress);
        model.addAttribute("userAttributes", assertion.getAttributes());
        return "index";
    }

}
