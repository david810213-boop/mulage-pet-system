package com.petgrooming.pet_system.controller;

import com.petgrooming.pet_system.dto.LoginRequest;
import com.petgrooming.pet_system.dto.RegisterRequest;
import com.petgrooming.pet_system.interceptor.MobileRedirectInterceptor;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.service.OperationLogService;
import com.petgrooming.pet_system.service.UserService;
import com.petgrooming.pet_system.utils.JwtUtils;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Pattern;

@Controller
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthMvcController {

    private final UserService userService;
    private final JwtUtils jwtUtils;
    private final OperationLogService operationLogService;
    private final LoginSessionWriter loginSessionWriter;

    /** 以單一斜線開頭、不含反斜線與控制字元的站內路徑。 */
    private static final Pattern LOCAL_PAGE = Pattern.compile("/(?![/\\\\])[^\\\\\\p{Cntrl}]*");

    @GetMapping("/login")
    public String loginPage(@RequestParam(required = false) String redirect,
            @RequestParam(required = false) String error,
            HttpServletRequest request,
            Model model) {
        model.addAttribute("loginRequest", new LoginRequest());
        model.addAttribute("redirect", redirect);
        if (error != null) {
            model.addAttribute("errorMsg", "帳號或密碼錯誤，請重新輸入");
        }
        return loginView(request);
    }

    // 手機開登入頁時顯示員工手機版的登入畫面，
    // 表單欄位、送出位置（/auth/login/submit）完全相同，只是換樣板；
    // 判斷規則跟員工手機版自動導向一致（見 MobileRedirectInterceptor.prefersMobile）
    private String loginView(HttpServletRequest request) {
        return MobileRedirectInterceptor.prefersMobile(request)
                ? "m/login" : "auth/login";
    }

    @PostMapping("/login/submit")
    public String loginSubmit(@Valid @ModelAttribute LoginRequest req,
            BindingResult bindingResult,
            @RequestParam(required = false) String redirect,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model) {

        if (bindingResult.hasErrors()) {
            model.addAttribute("redirect", redirect);
            return loginView(request);
        }

        Optional<User> userOpt;
        try {
            userOpt = userService.authenticate(req.getUsername(), req.getPassword());
        } catch (IllegalArgumentException e) {
            // 帳號被鎖定時，UserService.authenticate()
            // 會丟 AuthException 帶友善訊息（含剩餘分鐘數），跟單純密碼錯誤分開
            // 顯示，不要混在一起變成同一句「帳號或密碼錯誤」。
            model.addAttribute("redirect", redirect);
            model.addAttribute("errorMsg", e.getMessage());
            return loginView(request);
        }

        if (userOpt.isPresent()) {
            User user = userOpt.get();

            loginSessionWriter.start(response, user);
            operationLogService.log(user, "AUTH", "LOGIN", user.getUsername(), null);

            if (isLocalPage(redirect)) {
                return "redirect:" + redirect;
            }
            return "redirect:/dashboard";

        } else {
            return "redirect:/auth/login?error=true" +
                    (isLocalPage(redirect) ? "&redirect=" + URLEncoder.encode(redirect, StandardCharsets.UTF_8) : "");
        }
    }

    /**
     * 登入後只能回到本站頁面。redirect 來自網址參數，「//網域」「/\\網域」會被瀏覽器當成外部網址，
     * 不擋的話可以做出「真的登入頁、登入後跳到釣魚網站」的連結。
     */
    private static boolean isLocalPage(String redirect) {
        return redirect != null && LOCAL_PAGE.matcher(redirect).matches() && !redirect.startsWith("/auth");
    }

    @GetMapping("/register")
    public String registerPage(Model model) {
        model.addAttribute("registerRequest", new RegisterRequest());
        return "auth/register";
    }

    @PostMapping("/register/submit")
    public String registerSubmit(@Valid @ModelAttribute RegisterRequest req,
            BindingResult bindingResult,
            RedirectAttributes redirectAttributes,
            Model model) {

        if (bindingResult.hasErrors()) {
            model.addAttribute("registerRequest", req);
            return "auth/register";
        }

        try {
            userService.register(req);
            redirectAttributes.addFlashAttribute("successMsg", "註冊成功！請登入");
            return "redirect:/auth/login";

        } catch (IllegalArgumentException e) {
            model.addAttribute("registerRequest", req);
            model.addAttribute("errorMsg", e.getMessage());
            return "auth/register";
        }
    }

    @GetMapping("/logout")
    public String logout(HttpServletRequest request, HttpServletResponse response) {
        // /auth/logout 不經過 LoginInterceptor（見 WebConfig 排除清單），
        // 拿不到 request.getAttribute("tokenUsername")，改直接從 Cookie 解析 JWT
        String username = null;
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie c : cookies) {
                if ("JWT_TOKEN".equals(c.getName())) {
                    var claims = jwtUtils.parseToken(c.getValue());
                    if (claims != null) username = claims.getSubject();
                    break;
                }
            }
        }
        operationLogService.logByUsername(username, "AUTH", "LOGOUT", username, null);

        loginSessionWriter.clear(response);

        return "redirect:/auth/login";
    }
}
