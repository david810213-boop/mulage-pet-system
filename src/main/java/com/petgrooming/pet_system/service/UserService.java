package com.petgrooming.pet_system.service;

import org.springframework.data.domain.Sort;
import org.springframework.data.domain.PageRequest;
import com.petgrooming.pet_system.dto.ChangePasswordRequest;
import com.petgrooming.pet_system.dto.CreateStaffRequest;
import com.petgrooming.pet_system.dto.ResetPasswordRequest;
import com.petgrooming.pet_system.dto.UpdateProfileRequest;
import com.petgrooming.pet_system.dto.UserResponse;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.exception.AuthException;
import com.petgrooming.pet_system.exception.ErrorCode;
import com.petgrooming.pet_system.exception.MemberException;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {

    /** 會員搜尋最多回傳的筆數。 */
    private static final int SEARCH_LIMIT = 20;

    /** 員工與管理員密碼的最短長度。 */
    static final int MIN_PASSWORD_LENGTH = 8;

    private static final int MAX_PASSWORD_CHECKS = 5;
    private static final Duration PASSWORD_CHECK_WINDOW = Duration.ofMinutes(10);
    private static final int MAX_PHONE_CHANGES_PER_DAY = 10;

    /** 取代初始管理員密碼時的最短長度。 */
    private static final int MIN_ADMIN_PASSWORD_LENGTH = 12;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final PetRepository petRepository; // 會員搜尋支援寵物名
    private final RateLimiter rateLimiter;

    // ── 登入暴力破解防護 ─────────────────────────
    // 連續密碼答錯達到這個次數，帳號鎖定一段時間，鎖定期間內即使密碼正確
    // 也一律拒絕，避免帳密被無限次嘗試。用 @Value 讓店家/工程之後可以透過
    // Railway 環境變數調整門檻，不用改程式碼重新部署。只影響帳密登入
    // （AuthMvcController），LINE 顧客端用 idToken 驗證，不是猜密碼，
    // 不受影響。
    @Value("${LOGIN_MAX_FAILED_ATTEMPTS:5}")
    private int maxFailedAttempts;

    @Value("${LOGIN_LOCKOUT_MINUTES:15}")
    private int lockoutMinutes;

    // ── 1. 認證登入（回傳 Optional<User>，讓 Controller 自行決定處理方式）──
    // 帳號在鎖定期間時，直接丟 AuthException（帶友善訊息跟剩餘分鐘數），
    // 讓 Controller 可以跟「帳號或密碼錯誤」分開顯示不同文字，不會混淆使用者。
    public Optional<User> authenticate(String username, String password) {
        Optional<User> userOpt = userRepository.findByUsername(username)
                .filter(User::isActiveAccount)
                .filter(u -> !u.isPartTime());
        if (userOpt.isEmpty()) {
            return Optional.empty();
        }

        User user = userOpt.get();
        LocalDateTime now = LocalDateTime.now();

        if (user.getLockedUntil() != null) {
            if (user.getLockedUntil().isAfter(now)) {
                long minutesLeft = ChronoUnit.MINUTES.between(now, user.getLockedUntil()) + 1;
                throw new AuthException(ErrorCode.TOO_MANY_REQUESTS,
                        "登入失敗次數過多，帳號已暫時鎖定，請約 " + minutesLeft + " 分鐘後再試");
            }
            // 鎖定時間已過，清空鎖定狀態，允許重新開始嘗試
            user.setLockedUntil(null);
            user.setFailedLoginAttempts(0);
        }

        if (passwordEncoder.matches(password, user.getPassword())) {
            if (user.getFailedLoginAttempts() > 0) {
                user.setFailedLoginAttempts(0);
                userRepository.save(user);
            }
            return Optional.of(user);
        }

        // 密碼錯誤：累計失敗次數，達到門檻就鎖定帳號
        int attempts = user.getFailedLoginAttempts() + 1;
        if (attempts >= maxFailedAttempts) {
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(now.plusMinutes(lockoutMinutes));
        } else {
            user.setFailedLoginAttempts(attempts);
        }
        userRepository.save(user);
        return Optional.empty();
    }


    // ── 2. 查 User entity（AuthMvcController 登入後建立 Session 用）
    public User getUserEntityByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new MemberException(ErrorCode.NOT_FOUND, "找不到使用者：" + username));
    }

    // ── 店家後台備注會員特殊資訊（後台專用）─────────────────────────
    public String getAdminNote(String username) {
        return getUserEntityByUsername(username).getAdminNote();
    }

    @Transactional
    public String setAdminNote(String username, String adminNote) {
        User user = getUserEntityByUsername(username);
        user.setAdminNote(adminNote);
        userRepository.save(user);
        return user.getAdminNote();
    }

    // ── 4. 查自己的資料（DTO）─────────────────────────────────────────────
    public UserResponse getMe(String username) {
        return userRepository.findByUsername(username)
                .map(UserResponse::from)
                .orElseThrow(() -> new MemberException(ErrorCode.NOT_FOUND, "找不到使用者：" + username));
    }

    // ── 4.5 會員編輯自己的基本資料（年齡／職業／居住區域／來源）──────────
    public UserResponse updateProfile(String username, UpdateProfileRequest req) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new MemberException(ErrorCode.NOT_FOUND, "找不到使用者：" + username));

        if (req.getName() != null && !req.getName().isBlank()) {
            user.setName(req.getName().trim());
        }
        // 電話改成店家匯入、還沒被認領的既有會員電話時擋下來，
        // 避免老客人跳過認領自己重填，產生一人兩筆帳號。只在「電話有改」時檢查，
        // 不然原本就撞號的舊帳號會連其他欄位都改不了。回 409 讓 LIFF 導回新客報到認領。
        String newPhone = MemberImportService.normalizePhone(req.getPhone());
        String oldPhone = MemberImportService.normalizePhone(user.getPhone());
        if (!newPhone.equals(oldPhone)) {
            // 結果會透露這支電話是不是本店會員，不限次數的話可以拿來逐一查電話
            if (!rateLimiter.tryAcquire("profile-phone|" + username, MAX_PHONE_CHANGES_PER_DAY, Duration.ofDays(1))) {
                throw new MemberException(ErrorCode.TOO_MANY_REQUESTS, "今天修改電話的次數太多，請明天再試或聯繫店家");
            }
            userRepository.findFirstByPhoneAndLineUserIdIsNullAndRoleOrderByIdAsc(newPhone, UserRole.CUSTOMER)
                    .filter(u -> !u.getId().equals(user.getId()))
                    .ifPresent(u -> {
                        throw new MemberException(ErrorCode.CONFLICT, "這支電話是本店的既有會員資料，請回到「新客報到」輸入電話直接帶入，"
                                + "不需要重新填寫（店家代填請改用會員資料頁的手動綁定）");
                    });
        }
        user.setPhone(req.getPhone().trim()); // 電話改為必填，不再是「填了才更新」
        if (req.getAge() != null) {
            user.setAge(req.getAge());
        }
        if (req.getOccupation() != null) {
            user.setOccupation(req.getOccupation().isBlank() ? null : req.getOccupation().trim());
        }
        if (req.getResidenceArea() != null) {
            user.setResidenceArea(req.getResidenceArea().isBlank() ? null : req.getResidenceArea().trim());
        }
        if (req.getSource() != null) {
            user.setSource(req.getSource());
        }
        // 定型化契約要求蒐集的資料（皆選填，只需填一次）
        if (req.getMailingAddress() != null) {
            user.setMailingAddress(req.getMailingAddress().isBlank() ? null : req.getMailingAddress().trim());
        }
        if (req.getEmergencyContactName() != null) {
            user.setEmergencyContactName(req.getEmergencyContactName().isBlank() ? null : req.getEmergencyContactName().trim());
        }
        if (req.getEmergencyContactPhone() != null) {
            user.setEmergencyContactPhone(req.getEmergencyContactPhone().isBlank() ? null : req.getEmergencyContactPhone().trim());
        }
        if (req.getEmergencyContactRelation() != null) {
            user.setEmergencyContactRelation(req.getEmergencyContactRelation().isBlank() ? null : req.getEmergencyContactRelation().trim());
        }
        // 第一次完整填寫基本資料時記錄時間點，供後台判斷「已完成資料填寫」的會員數
        if (user.getProfileCompletedAt() == null
                && user.getAge() != null
                && user.getOccupation() != null
                && user.getResidenceArea() != null
                && user.getSource() != null) {
            user.setProfileCompletedAt(LocalDateTime.now());
        }

        return UserResponse.from(userRepository.save(user));
    }

    // ── 5. 查所有使用者（ADMIN）──────────────────────────────────────────
    public List<UserResponse> getAllUsers() {
        return userRepository.findAll().stream().map(UserResponse::from).toList();
    }

    // ── 6. 查所有員工（ADMIN）────────────────────────────────────────────
    public List<UserResponse> getAllStaff() {
        return userRepository.findByRole(UserRole.STAFF).stream().map(UserResponse::from).toList();
    }

    public List<User> getAllCustomers() {
        return userRepository.findByRole(UserRole.CUSTOMER);
    }

    public long countCustomers() {
        return userRepository.countByRole(UserRole.CUSTOMER);
    }

    /** 依建立順序（id 由小到大）的前 limit 位會員，跟 getAllCustomers() 的順序相同。 */
    public List<User> firstCustomers(int limit) {
        return userRepository.findByRole(UserRole.CUSTOMER,
                PageRequest.of(0, limit, Sort.by("id")));
    }

    // 現場開單時依姓名/帳號搜尋會員（解決 LINE 登入會員帳號是 line_xxx 內碼，
    // 店家不可能知道要打什麼的問題）
    public List<User> searchCustomers(String keyword) {
        if (keyword == null || keyword.isBlank())
            return List.of();
        String kw = keyword.trim().toLowerCase();
        // 電話也能搜（輸入 3 碼以上數字，忽略 - 與空白）
        String digits = kw.replaceAll("[^0-9]", "");
        return getAllCustomers().stream()
                .filter(u -> !u.isAnonymized())
                .filter(u -> (u.getName() != null && u.getName().toLowerCase().contains(kw))
                        || u.getUsername().toLowerCase().contains(kw)
                        || (digits.length() >= 3 && u.getPhone() != null
                                && u.getPhone().replaceAll("[^0-9]", "").contains(digits)))
                .limit(SEARCH_LIMIT)
                .toList();
    }

    // ── 會員搜尋支援寵物名 ──────────────────────
    // 回傳「會員帳號 → 符合關鍵字的毛孩名字（多隻用、隔開）」，已停用的毛孩不算。
    // 各個會員列表／搜尋共用這一支，搜尋結果可以標出「毛孩：盆莓」方便分辨同名會員。
    public Map<String, String> petNamesMatching(String keyword) {
        Map<String, String> result = new LinkedHashMap<>();
        if (keyword == null || keyword.isBlank()) return result;
        for (var pet : petRepository.findByNameContainingIgnoreCase(keyword.trim())) {
            if (pet.isDeleted() || pet.getOwner() == null || pet.getOwner().getRole() != UserRole.CUSTOMER) continue;
            result.merge(pet.getOwner().getUsername(), pet.getName(), (a, b) -> a + "、" + b);
        }
        return result;
    }

    // 姓名／帳號／電話＋寵物名一起搜，回傳會員與（如果是靠寵物名搜到的）毛孩名字
    public List<Map.Entry<User, String>> searchCustomersIncludingPets(String keyword) {
        if (keyword == null || keyword.isBlank()) return List.of();
        Map<String, String> pets = petNamesMatching(keyword);
        Map<String, Map.Entry<User, String>> found = new LinkedHashMap<>();
        for (User u : searchCustomers(keyword)) {
            found.put(u.getUsername(), new AbstractMap.SimpleEntry<>(u, pets.get(u.getUsername())));
        }
        for (var e : pets.entrySet()) {
            if (found.size() >= 20) break;
            if (!found.containsKey(e.getKey())) {
                userRepository.findByUsername(e.getKey()).ifPresent(u ->
                        found.put(u.getUsername(), new AbstractMap.SimpleEntry<>(u, e.getValue())));
            }
        }
        return List.copyOf(found.values());
    }

    // 經手人下拉選單（員工＋管理者），只給 id 跟姓名，不把整個 User 丟進頁面
    /** 經手人選單：啟用中的員工（含代班）與管理員，只給 id、姓名。 */
    public List<Map<String, Object>> operatorOptions() {
        List<User> list = new ArrayList<>(getAllStaffEntities());
        list.addAll(getAllAdminEntities());
        return list.stream()
                .filter(User::isActiveAccount)
                .<Map<String, Object>>map(u -> Map.of("id", u.getId(),
                        "name", u.getName() == null || u.getName().isBlank() ? u.getUsername() : u.getName()))
                .toList();
    }

    /** 啟用中的正職員工與管理員（不含代班），店內 LINE 通知發給他們。 */
    public List<User> activeStaffAndAdmins() {
        List<User> list = new ArrayList<>(getAllStaffEntities());
        list.addAll(getAllAdminEntities());
        return list.stream().filter(User::isActiveAccount).filter(u -> !u.isPartTime()).toList();
    }

    /** 啟用中的管理員（店長與管理員），LINE 訊息額度快用完時通知他們。 */
    public List<User> activeAdmins() {
        return getAllAdminEntities().stream().filter(User::isActiveAccount).toList();
    }

    /** 啟用中的員工（含代班），拆分積分等「選一位員工」的選單用；停用的員工只留在歷史紀錄與篩選。 */
    public List<User> activeStaffEntities() {
        return getAllStaffEntities().stream().filter(User::isActiveAccount).toList();
    }

    public List<User> getAllStaffEntities() {
        return userRepository.findByRole(UserRole.STAFF);
    }

    public List<User> getAllAdminEntities() {
        return userRepository.findByRole(UserRole.ADMIN);
    }

    public User getUserEntityById(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new MemberException(ErrorCode.NOT_FOUND, "找不到使用者：" + id));
    }

    // ── 8. LINE 登入：依 lineUserId 查找會員，找不到就自動建立（CUSTOMER）──
    // 回傳 [User, isNewMember]
    public AbstractMap.SimpleEntry<User, Boolean> findOrCreateByLine(String lineUserId, String displayName) {
        Optional<User> existing = userRepository.findByLineUserId(lineUserId);
        if (existing.isPresent()) {
            return new AbstractMap.SimpleEntry<>(existing.get(), false);
        }

        // LINE 會員沒有帳密登入需求，username/password 用內部規則產生佔位值
        User newUser = User.builder()
                .username("line_" + lineUserId)
                .password(passwordEncoder.encode(UUID.randomUUID().toString()))
                .name(displayName != null ? displayName : "LINE會員")
                .role(UserRole.CUSTOMER)
                .lineUserId(lineUserId)
                .isActive(true)
                .build();

        return new AbstractMap.SimpleEntry<>(userRepository.save(newUser), true);
    }

    public UserResponse createStaff(CreateStaffRequest req) {
        requirePasswordLength(req.getPassword());
        if (userRepository.existsByUsername(req.getUsername())) {
            throw new MemberException("帳號已存在：" + req.getUsername());
        }
        User staff = User.builder()
                .username(req.getUsername())
                .password(passwordEncoder.encode(req.getPassword()))
                .name(req.getName())
                .role(UserRole.STAFF)
                .isActive(true)
                .build();
        return UserResponse.from(userRepository.save(staff));
    }

    /**
     * 管理員修改會員電話（顧客報到打錯、換門號）。電話正規化後必須是 09 開頭 10 碼；
     * 同一支電話已經屬於其他會員時擋下，那種情況應該用手動綁定把兩筆合併。
     *
     * @return 修改前的電話（寫操作紀錄用）
     */
    @Transactional
    public String adminUpdatePhone(String username, String rawPhone) {
        String phone = MemberImportService.normalizePhone(rawPhone);
        if (!phone.matches("09\\d{8}")) {
            throw new MemberException("手機號碼格式不正確，請輸入 09 開頭的 10 碼數字");
        }
        User user = getUserEntityByUsername(username);
        String old = user.getPhone();
        if (phone.equals(old)) {
            throw new MemberException("電話沒有變更");
        }
        userRepository.findAllByPhone(phone).stream()
                .filter(other -> !other.getId().equals(user.getId()))
                .findFirst()
                .ifPresent(other -> {
                    throw new MemberException("這支電話已經是會員「" + other.getName() + "」（" + other.getUsername()
                            + "）在使用；如果是同一位顧客，請到匯入資料那筆用「合併到這個帳號」手動綁定");
                });
        user.setPhone(phone);
        userRepository.save(user);
        return old;
    }

    /** 新增代班：只有姓名（選填電話），帳號密碼用佔位值，不能登入。 */
    public UserResponse createPartTimeStaff(String name, String phone) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            throw new MemberException("請填寫代班姓名");
        }
        User staff = User.builder()
                .username("parttime_" + UUID.randomUUID().toString().substring(0, 8))
                .password(passwordEncoder.encode(UUID.randomUUID().toString()))
                .name(withPartTimeLabel(trimmed))
                .phone(phone == null || phone.isBlank() ? null : phone.trim())
                .role(UserRole.STAFF)
                .partTime(true)
                .isActive(true)
                .build();
        return UserResponse.from(userRepository.save(staff));
    }

    /** 代班轉正職：補設登入帳號密碼，姓名拿掉「（代班）」，積分紀錄不變。 */
    public void promotePartTimeStaff(Long userId, String username, String password) {
        User user = getUserEntityById(userId);
        if (!user.isPartTime()) {
            throw new MemberException("這位員工不是代班");
        }
        if (username == null || username.isBlank()) {
            throw new MemberException("請填寫帳號");
        }
        requirePasswordLength(password);
        if (userRepository.existsByUsername(username.trim())) {
            throw new MemberException("帳號已存在：" + username.trim());
        }
        user.setUsername(username.trim());
        user.setPassword(passwordEncoder.encode(password));
        user.setName(user.getName().replace(PART_TIME_LABEL, ""));
        user.setPartTime(false);
        userRepository.save(user);
    }

    /** 停用／重新啟用員工。停用後不能登入、不出現在經手人選單，積分紀錄保留。 */
    public void setStaffActive(Long userId, boolean active, User operator) {
        User user = getUserEntityById(userId);
        if (!user.isStaffOrAdmin()) {
            throw new MemberException("只能停用員工帳號");
        }
        if (!active && operator != null && operator.getId().equals(userId)) {
            throw new MemberException("不能停用自己的帳號");
        }
        if (!active && user.isAdmin()) {
            requireAnotherActiveAdmin(userId);
        }
        user.setIsActive(active);
        if (!active) {
            user.revokeSessions(); // 之後重新啟用時，停用前的登入不會跟著恢復
        }
        userRepository.save(user);
    }

    /** 設為管理員／取消管理員。代班要先轉正職；不能改自己，也要保留至少一位啟用中的管理員。 */
    public void setStaffAdmin(Long userId, boolean admin, User operator) {
        User user = getUserEntityById(userId);
        if (!user.isStaffOrAdmin()) {
            throw new MemberException("只能調整員工帳號");
        }
        if (operator != null && operator.getId().equals(userId)) {
            throw new MemberException("不能調整自己的管理員權限");
        }
        if (admin && user.isPartTime()) {
            throw new MemberException("代班不能登入，請先轉正職再設為管理員");
        }
        if (!admin && user.isAdmin()) {
            requireAnotherActiveAdmin(userId);
        }
        user.setRole(admin ? UserRole.ADMIN : UserRole.STAFF);
        userRepository.save(user);
    }

    /** 員工清單：正職、代班與管理員，啟用中的排前面。 */
    public List<UserResponse> getStaffAndAdmins() {
        List<User> list = new ArrayList<>(getAllAdminEntities());
        list.addAll(getAllStaffEntities());
        return list.stream()
                .sorted(Comparator.comparing((User u) -> !u.isActiveAccount()))
                .map(UserResponse::from)
                .toList();
    }

    private void requireAnotherActiveAdmin(Long userId) {
        boolean hasOther = getAllAdminEntities().stream()
                .anyMatch(a -> !a.getId().equals(userId) && a.isActiveAccount() && !a.isPartTime());
        if (!hasOther) {
            throw new MemberException("至少要保留一位啟用中的管理員");
        }
    }

    private static final String PART_TIME_LABEL = "（代班）";

    private static String withPartTimeLabel(String name) {
        return name.endsWith(PART_TIME_LABEL) ? name : name + PART_TIME_LABEL;
    }

    // ── 9. ADMIN 重設員工／管理員密碼（不需驗證舊密碼，僅 ADMIN 可操作）──────
    public void resetPassword(Long userId, ResetPasswordRequest req) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new MemberException(ErrorCode.NOT_FOUND, "找不到使用者：" + userId));
        if (user.isCustomer()) {
            // 顧客帳號走 LINE 登入，沒有密碼登入需求，不開放重設
            throw new MemberException("顧客帳號不支援密碼重設");
        }
        if (user.isPartTime()) {
            throw new MemberException("代班不能登入，需要登入請改用「轉正職」設定帳號密碼");
        }
        requirePasswordLength(req.getNewPassword());
        // 重設通常是因為密碼可能外流，用舊密碼設定的 PIN 碼與已登入的裝置也要一起失效
        user.setSwitchPin(null);
        user.revokeSessions();
        user.setPassword(passwordEncoder.encode(req.getNewPassword()));
        userRepository.save(user);
    }

    // ── 10. 員工／管理員自行修改密碼（需驗證舊密碼）─────────────────────
    public void changePassword(String username, ChangePasswordRequest req) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new MemberException(ErrorCode.NOT_FOUND, "找不到使用者：" + username));

        requireCurrentPassword(user, req.getOldPassword());
        if (user.isMustChangePassword()) {
            requireStrongReplacement(req.getOldPassword(), req.getNewPassword());
            user.setMustChangePassword(false);
        }
        requirePasswordLength(req.getNewPassword());
        user.revokeSessions();
        user.setPassword(passwordEncoder.encode(req.getNewPassword()));
        userRepository.save(user);
    }

    /** 拿到別人已登入的裝置時，不能靠這裡一直試出密碼。 */
    private void requireCurrentPassword(User user, String password) {
        String key = "current-password|" + user.getId();
        if (!rateLimiter.tryAcquire(key, MAX_PASSWORD_CHECKS, PASSWORD_CHECK_WINDOW)) {
            throw new MemberException(ErrorCode.TOO_MANY_REQUESTS, "密碼嘗試次數太多，請 10 分鐘後再試");
        }
        if (!passwordEncoder.matches(password, user.getPassword())) {
            throw new MemberException("目前密碼不正確");
        }
        rateLimiter.reset(key);
    }

    private static void requirePasswordLength(String password) {
        if (password == null || password.isBlank() || password.length() < MIN_PASSWORD_LENGTH) {
            throw new MemberException("密碼至少需要 " + MIN_PASSWORD_LENGTH + " 個字元");
        }
    }

    /** 取代初始密碼時的要求：初始密碼曾放在部署平台的環境變數，不能沿用，也不能換成容易猜的。 */
    private static void requireStrongReplacement(String oldPassword, String newPassword) {
        if (newPassword == null || newPassword.length() < MIN_ADMIN_PASSWORD_LENGTH) {
            throw new MemberException("新密碼至少要 " + MIN_ADMIN_PASSWORD_LENGTH + " 個字元");
        }
        if (newPassword.equals(oldPassword)) {
            throw new MemberException("新密碼不能跟初始密碼相同");
        }
    }

    // ── 切換使用者用的 PIN 碼 ─────────────────────────────────
    // 員工/管理員自己設定 4 位數 PIN（需先驗證密碼，避免旁人隨便亂設）
    public void setSwitchPin(String username, String currentPassword, String newPin) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new MemberException(ErrorCode.NOT_FOUND, "找不到使用者：" + username));

        requireCurrentPassword(user, currentPassword);
        if (newPin == null || !newPin.matches("\\d{4}")) {
            throw new MemberException("PIN 碼必須是 4 位數字");
        }
        user.setSwitchPin(passwordEncoder.encode(newPin));
        userRepository.save(user);
    }

    // 驗證 PIN 是否正確，用於快速切換使用者（不需要輸入完整密碼）
    public boolean verifySwitchPin(User user, String pin) {
        if (user.getSwitchPin() == null) return false;
        return passwordEncoder.matches(pin, user.getSwitchPin());
    }

    public Optional<User> findByUsername(String username) {
        return userRepository.findByUsername(username);
    }
}
