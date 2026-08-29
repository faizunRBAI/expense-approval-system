package com.enterprise.expense.web;

import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Serves the browser-facing dashboard. */
@Controller
public class WebController {

  private final BigDecimal financeThreshold;
  private final String appVersion;

  public WebController(
      @Value("${app.approval.finance-threshold:500.00}") BigDecimal financeThreshold,
      @Value("${app.version:1.0.0}") String appVersion) {
    this.financeThreshold = financeThreshold;
    this.appVersion = appVersion;
  }

  /** Renders the single-page dashboard. */
  @GetMapping({"/", "/dashboard"})
  public String dashboard(Model model) {
    model.addAttribute("financeThreshold", financeThreshold);
    model.addAttribute("appVersion", appVersion);
    return "dashboard";
  }
}
