package com.finledger.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class LegacyDocsController {

    @GetMapping({"/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**"})
    public String redirectToWorkbench() {
        return "redirect:/";
    }
}
