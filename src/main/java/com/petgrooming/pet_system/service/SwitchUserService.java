package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.MemberException;
import com.petgrooming.pet_system.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * 共用裝置切換使用者：網頁版切換頁與手機版右上角頭像共用同一套名單與 PIN 碼檢查。
 * 只有自己設過 PIN 碼的正職員工與管理員能被切換過去，驗證的是目標帳號自己的 PIN。
 */
@Service
@RequiredArgsConstructor
public class SwitchUserService {

    private static final int MAX_PIN_ATTEMPTS = 5;
    private static final Duration PIN_WINDOW = Duration.ofMinutes(10);
    private static final int MAX_PIN_ATTEMPTS_PER_DAY = 20;

    private final UserService userService;
    private final RateLimiter rateLimiter;

    public List<User> candidates() {
        return userService.activeStaffAndAdmins().stream()
                .filter(u -> u.getSwitchPin() != null)
                .toList();
    }

    /** PIN 碼正確才回傳目標帳號，否則丟出可直接顯示給使用者的錯誤。 */
    public User verify(Long targetUserId, String pin) {
        User target = userService.getUserEntityById(targetUserId);
        if (!target.isStaffOrAdmin() || target.getSwitchPin() == null
                || !target.isActiveAccount() || target.isPartTime()) {
            throw new MemberException(ErrorCode.NOT_FOUND, "找不到這個帳號，或對方尚未設定 PIN 碼");
        }

        // PIN 只有 4 位數，不限次數的話一萬次內一定猜得到，員工就能切換成管理員
        String attemptKey = "switch-pin|" + target.getId();
        if (!rateLimiter.tryAcquire(attemptKey, MAX_PIN_ATTEMPTS, PIN_WINDOW)) {
            throw new MemberException(ErrorCode.TOO_MANY_REQUESTS,
                    "PIN 碼嘗試次數太多，請 10 分鐘後再試，或登出後用密碼登入");
        }
        // 每 10 分鐘 5 次，連續試兩週仍可能猜中，所以再限制一天的總次數（切換成功就重新計算）
        String dailyKey = "switch-pin-day|" + target.getId();
        if (!rateLimiter.tryAcquire(dailyKey, MAX_PIN_ATTEMPTS_PER_DAY, Duration.ofDays(1))) {
            throw new MemberException(ErrorCode.TOO_MANY_REQUESTS, "今天 PIN 碼嘗試次數太多，請登出後用密碼登入");
        }
        if (!userService.verifySwitchPin(target, pin)) {
            throw new MemberException("PIN 碼錯誤，請重新輸入");
        }
        rateLimiter.reset(attemptKey);
        rateLimiter.reset(dailyKey);
        return target;
    }
}
