package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.exception.AuthException;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.model.LineBindToken;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.LineBindTokenRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * 店員/店家綁定 LINE 帳號——產生一次性驗證碼、驗證碼兌換綁定。
 */
@Service
@RequiredArgsConstructor
public class LineBindService {

    private static final int CODE_EXPIRY_MINUTES = 10;
    private final LineBindTokenRepository lineBindTokenRepository;
    private final UserRepository userRepository;
    private final SecureRandom random = new SecureRandom();

    // 產生一組 6 位數驗證碼給指定店員帳號使用
    @Transactional
    public String generateCode(String targetUsername) {
        String code = String.format("%06d", random.nextInt(1_000_000));
        lineBindTokenRepository.save(LineBindToken.builder()
                .code(code)
                .targetUsername(targetUsername)
                .build());
        return code;
    }

    // 手機那端輸入驗證碼 + LINE userId，兌換綁定
    @Transactional
    public User bindByCode(String code, String lineUserId) {
        LineBindToken token = lineBindTokenRepository.findByCodeAndUsedFalse(code)
                .orElseThrow(() -> new AuthException(ErrorCode.BUSINESS_RULE, "驗證碼不存在或已使用過，請回後台重新產生"));

        long minutesElapsed = ChronoUnit.MINUTES.between(token.getCreatedAt(), LocalDateTime.now());
        if (minutesElapsed > CODE_EXPIRY_MINUTES) {
            throw new AuthException(ErrorCode.BUSINESS_RULE,
                    "驗證碼已過期（超過 " + CODE_EXPIRY_MINUTES + " 分鐘），請回後台重新產生");
        }

        User user = userRepository.findByUsername(token.getTargetUsername())
                .orElseThrow(() -> new AuthException(ErrorCode.NOT_FOUND, "找不到對應的帳號"));

        // 同一個 LINE 綁在兩個員工帳號上，每則店內通知會收到兩次
        userRepository.findByNotifyLineUserId(lineUserId).stream()
                .filter(other -> !other.getId().equals(user.getId()))
                .findFirst()
                .ifPresent(other -> {
                    throw new AuthException(ErrorCode.CONFLICT, "這個 LINE 已經綁定在員工帳號「" + other.getName()
                            + "」，請先在那個帳號的「綁定 LINE」頁解除綁定");
                });

        // 綁的是「通知用 LINE」，不動顧客登入用的 lineUserId，所以老闆的 LINE 同時是會員帳號也能綁
        user.setNotifyLineUserId(lineUserId);
        userRepository.save(user);

        token.setUsed(true);
        lineBindTokenRepository.save(token);

        return user;
    }

    /** 解除員工帳號的通知用 LINE（換手機、離職時用）。 */
    @Transactional
    public void unbind(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new AuthException(ErrorCode.NOT_FOUND, "找不到對應的帳號"));
        user.setNotifyLineUserId(null);
        userRepository.save(user);
    }
}
