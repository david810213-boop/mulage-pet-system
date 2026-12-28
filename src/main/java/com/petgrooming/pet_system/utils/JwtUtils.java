package com.petgrooming.pet_system.utils;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@Component
public class JwtUtils {

    // 不放預設值：程式碼是公開的，寫死的密鑰等於任何人都能偽造管理員登入
    @Value("${JWT_SECRET:}")
    private String secretString;

    private Key key;

    @PostConstruct
    public void init() {
        if (secretString.isBlank()) {
            log.warn("尚未設定環境變數 JWT_SECRET，這次啟動使用隨機密鑰，重新啟動後所有人都要重新登入。"
                    + "正式環境請設定一組隨機產生、至少 32 字元的 JWT_SECRET。");
            this.key = Keys.secretKeyFor(SignatureAlgorithm.HS256);
            return;
        }
        this.key = Keys.hmacShaKeyFor(secretString.getBytes(StandardCharsets.UTF_8));
    }

    // Token 有效時間：設定為 24 小時（單位：毫秒）
    private static final long EXPIRATION_TIME = 86400000;

    /**
     * 生成 Token (給 AuthMvcController 登入成功時呼叫)
     * 
     * @param username 使用者帳號 (Subject)
     * @param role     使用者角色 (例如: ADMIN, USER)
     * @return 加密後的 JWT 字串
     */
    public String generateToken(String username, String role) {
        return generateToken(username, role, "WEB");
    }

    /**
     * 生成 Token，並標記來源 (給 AuthMvcController / LineAuthController 登入成功時呼叫)
     *
     * @param username 使用者帳號 (Subject)
     * @param role     使用者角色 (例如: ADMIN, STAFF, CUSTOMER)
     * @param source   登入來源："WEB"（店家後台帳密登入）或 "LINE"（顧客 LIFF 登入），
     *                 之後可用來區分請求來源，做差異化邏輯
     * @return 加密後的 JWT 字串
     */
    public String generateToken(String username, String role, String source) {
        return generateToken(username, role, source, null);
    }

    /**
     * CSRF Token 防護——店家後台帳密登入時額外帶入
     * 一組隨機產生的 csrfToken，內嵌進 JWT 的 claim 裡（跟 role/source 一樣
     * 靠簽章保護，外部無法偽造）。呼叫端同時要把這個值另外用一個可讀 Cookie
     * 存起來（見 CookieUtils.buildReadableCookieHeader()），前端才能在高風險
     * 操作時讀出來一起送出。csrfToken 傳 null 代表不需要這個機制（例如 LINE
     * 顧客端登入，維持現有兩個 overload 呼叫端完全不用改）。
     */
    public String generateToken(String username, String role, String source, String csrfToken) {
        return generateToken(username, role, source, csrfToken, 0);
    }

    /** sessionVersion 為帳號目前的登入憑證版本，之後版本改變這個 token 就失效。 */
    public String generateToken(String username, String role, String source, String csrfToken, int sessionVersion) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(SESSION_VERSION_CLAIM, sessionVersion);
        claims.put("role", role); // 把角色權限塞進 Payload
        claims.put("source", source);
        if (csrfToken != null) {
            claims.put("csrf", csrfToken);
        }

        return Jwts.builder()
                .setClaims(claims)
                .setSubject(username)
                .setIssuedAt(new Date(System.currentTimeMillis()))
                .setExpiration(new Date(System.currentTimeMillis() + EXPIRATION_TIME))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    /** JWT 裡標記「必須先改密碼」的欄位名稱。 */
    public static final String PASSWORD_CHANGE_CLAIM = "pwc";

    private static final String SESSION_VERSION_CLAIM = "sv";

    /** 加上版本欄位之前發出的 token 沒有這個欄位，視為 0（帳號的初始版本）。 */
    public static int sessionVersionOf(Claims claims) {
        Integer version = claims.get(SESSION_VERSION_CLAIM, Integer.class);
        return version == null ? 0 : version;
    }

    /** 員工網頁登入用；passwordChangeRequired 為 true 時，這個 token 只能用來改密碼（見 PasswordChangeInterceptor）。 */
    public String generateStaffToken(String username, String role, String csrfToken, boolean passwordChangeRequired,
                                     int sessionVersion) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(SESSION_VERSION_CLAIM, sessionVersion);
        claims.put("role", role);
        claims.put("source", "WEB");
        claims.put("csrf", csrfToken);
        if (passwordChangeRequired) {
            claims.put(PASSWORD_CHANGE_CLAIM, true);
        }
        return Jwts.builder()
                .setClaims(claims)
                .setSubject(username)
                .setIssuedAt(new Date(System.currentTimeMillis()))
                .setExpiration(new Date(System.currentTimeMillis() + EXPIRATION_TIME))
                .signWith(key, SignatureAlgorithm.HS256)
                .compact();
    }

    /**
     * 解析並驗證 Token (給 Interceptor 攔截器檢查通行證時呼叫)
     * 
     * @param token 前端帶過來的 JWT 字串
     * @return 裡面的 Claims 資料主體，如果驗證失敗會回傳 null
     */
    public Claims parseToken(String token) {
        try {
            return Jwts.parserBuilder()
                    .setSigningKey(key)
                    .build()
                    .parseClaimsJws(token)
                    .getBody();
        } catch (JwtException | IllegalArgumentException e) {
            // 當 Token 過期、被篡改、格式不對，都會觸發異常
            log.debug("JWT 驗證失敗：{}", e.getMessage());
            return null; // 驗證失敗就回傳 null
        }
    }
}
