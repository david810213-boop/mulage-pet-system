package com.petgrooming.pet_system.repository;

import com.petgrooming.pet_system.enums.UserRole;
import java.time.LocalDateTime;

/** 每次請求核對登入狀態要用的欄位，不載入整個 User。 */
public interface SessionState {

    UserRole getRole();

    Boolean getActive();

    boolean getPartTime();

    LocalDateTime getAnonymizedAt();

    int getSessionVersion();

    /** 停用、代班、已匿名化的帳號不能再使用；token 的版本跟帳號目前的版本不同，代表密碼改過或被強制登出。 */
    default boolean accepts(int tokenVersion) {
        return !Boolean.FALSE.equals(getActive())
                && !getPartTime()
                && getAnonymizedAt() == null
                && getSessionVersion() == tokenVersion;
    }
}
