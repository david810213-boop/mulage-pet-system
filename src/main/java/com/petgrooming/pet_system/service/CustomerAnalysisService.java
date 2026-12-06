package com.petgrooming.pet_system.service;

import com.petgrooming.pet_system.dto.CustomerAnalysisResponse;
import com.petgrooming.pet_system.enums.AppointmentStatus;
import com.petgrooming.pet_system.enums.UserRole;
import com.petgrooming.pet_system.model.Appointment;
import com.petgrooming.pet_system.model.User;
import com.petgrooming.pet_system.enums.MemberCardTier;
import com.petgrooming.pet_system.model.Pet;
import com.petgrooming.pet_system.model.Wallet;
import com.petgrooming.pet_system.model.WalkInOrder;
import com.petgrooming.pet_system.repository.AppointmentRepository;
import com.petgrooming.pet_system.repository.PetRepository;
import com.petgrooming.pet_system.repository.UserRepository;
import com.petgrooming.pet_system.repository.WalkInOrderRepository;
import com.petgrooming.pet_system.repository.WalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CustomerAnalysisService {

    private final UserRepository userRepository;
    private final AppointmentRepository appointmentRepository;
    private final WalkInOrderRepository walkInOrderRepository;
    private final WalletRepository walletRepository;
    private final PetRepository petRepository;

    // 關懷名單條件（店家 2026-12-07 確認，之後要改再調）
    static final int DORMANT_MIN_BALANCE = 1000;
    static final int DORMANT_DAYS = 60;
    static final int EXPIRING_DAYS = 30;
    private static final List<String> AGE_ORDER =
            List.of("20歲以下", "20-29歲", "30-39歲", "40-49歲", "50-59歲", "60歲以上", "未填寫");
    // 會員只寫區名沒寫「區」時補上（例如「三重」→「三重區」），只認得店家附近的新北市、台北市行政區
    private static final Set<String> DISTRICTS = Set.of(
            "三重", "蘆洲", "新莊", "板橋", "五股", "泰山", "林口", "土城", "樹林", "鶯歌", "三峽", "中和", "永和",
            "新店", "汐止", "淡水", "八里", "深坑", "石碇", "坪林", "烏來", "瑞芳", "平溪", "雙溪", "貢寮", "金山",
            "萬里", "石門", "三芝", "中正", "大同", "中山", "松山", "大安", "萬華", "信義", "士林", "北投", "內湖",
            "南港", "文山");

    @Transactional(readOnly = true)
    public CustomerAnalysisResponse getOverview() {
        List<User> customers = userRepository.findByRole(UserRole.CUSTOMER);

        // 每位會員的「有效預約數」（排除已取消），用來判斷新客／回流客
        Map<Long, Long> validAppointmentCountByUser = appointmentRepository.findAll().stream()
                .filter(a -> a.getStatus() != AppointmentStatus.CANCELLED)
                .filter(a -> a.getUser() != null)
                .collect(Collectors.groupingBy(a -> a.getUser().getId(), Collectors.counting()));

        long newCustomers = 0;
        long returningCustomers = 0;
        long neverBooked = 0;

        for (User c : customers) {
            long count = validAppointmentCountByUser.getOrDefault(c.getId(), 0L);
            if (count == 0) neverBooked++;
            else if (count == 1) newCustomers++;
            else returningCustomers++;
        }

        long profileCompleted = customers.stream()
                .filter(c -> c.getProfileCompletedAt() != null)
                .count();

        return CustomerAnalysisResponse.builder()
                .totalCustomers(customers.size())
                .newCustomers(newCustomers)
                .returningCustomers(returningCustomers)
                .neverBookedCustomers(neverBooked)
                .profileCompletedCount(profileCompleted)
                .profileCompletionRate(customers.isEmpty() ? 0.0
                        : Math.round(profileCompleted * 1000.0 / customers.size()) / 10.0)
                .ageBreakdown(ageBreakdown(customers))
                .occupationBreakdown(buildBreakdown(customers,
                        c -> c.getOccupation() == null || c.getOccupation().isBlank() ? "未填寫" : c.getOccupation().trim()))
                .areaBreakdown(buildBreakdown(customers, c -> normalizeArea(c.getResidenceArea())))
                .sourceBreakdown(buildBreakdown(customers,
                        c -> c.getSource() == null ? "未填寫" : c.getSource().getLabel()))
                .newThisMonth(newThisMonth(customers))
                .cardTierBreakdown(cardTierBreakdown())
                .dormantHighBalance(dormantHighBalance(customers))
                .expiringCards(expiringCards())
                .build();
    }

    /** 「三重」「新北市三重區」都算「三重區」；其他寫法照原樣，空白算「未填寫」。 */
    static String normalizeArea(String raw) {
        if (raw == null || raw.isBlank()) return "未填寫";
        String area = raw.trim().replaceFirst("^(新北市|台北市|臺北市)", "");
        if (DISTRICTS.contains(area)) return area + "區";
        return area.isEmpty() ? raw.trim() : area;
    }

    // 年齡是有順序的區間，照年齡排而不是照人數排
    private Map<String, Long> ageBreakdown(List<User> customers) {
        Map<String, Long> counted = customers.stream()
                .collect(Collectors.groupingBy(this::ageGroupOf, Collectors.counting()));
        Map<String, Long> ordered = new LinkedHashMap<>();
        AGE_ORDER.forEach(k -> ordered.put(k, counted.getOrDefault(k, 0L)));
        return ordered;
    }

    // 匯入的舊會員加入日期都是匯入當天，不算新加入
    private static long newThisMonth(List<User> customers) {
        LocalDate first = LocalDate.now(ZoneId.of("Asia/Taipei")).withDayOfMonth(1);
        return customers.stream()
                .filter(c -> c.getCreatedAt() != null && !c.getCreatedAt().toLocalDate().isBefore(first))
                .filter(c -> c.getUsername() == null || !c.getUsername().startsWith("imported_"))
                .count();
    }

    private Map<String, Long> cardTierBreakdown() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Taipei"));
        Map<String, Long> counted = walletRepository.findAll().stream()
                .filter(w -> w.getCardTier() != null && w.getCardTier() != MemberCardTier.NONE)
                .collect(Collectors.groupingBy(w -> w.getCardExpiresAt() != null && w.getCardExpiresAt().isBefore(today)
                        ? "已過期" : w.getCardTier().getLabel(), Collectors.counting()));
        // 依卡別高到低，已過期放最後
        Map<String, Long> ordered = new LinkedHashMap<>();
        for (int i = MemberCardTier.values().length - 1; i >= 0; i--) {
            String label = MemberCardTier.values()[i].getLabel();
            if (counted.containsKey(label)) ordered.put(label, counted.get(label));
        }
        if (counted.containsKey("已過期")) ordered.put("已過期", counted.get("已過期"));
        return ordered;
    }

    /** 錢包餘額達門檻、最後一次來店超過 DORMANT_DAYS 天或從未在系統消費的會員，餘額高的排前面。 */
    private List<CustomerAnalysisResponse.DormantMember> dormantHighBalance(List<User> customers) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Taipei"));
        LocalDate cutoff = today.minusDays(DORMANT_DAYS);
        Map<Long, User> byId = customers.stream().collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
        List<Wallet> wallets = walletRepository.findAll().stream()
                .filter(w -> w.getBalance() != null && w.getBalance() >= DORMANT_MIN_BALANCE)
                .filter(w -> w.getUser() != null && byId.containsKey(w.getUser().getId()))
                .toList();
        if (wallets.isEmpty()) return List.of();

        Map<Long, LocalDate> lastVisit = new HashMap<>();
        appointmentRepository.findAll().stream()
                .filter(a -> a.getStatus() != AppointmentStatus.CANCELLED && a.getUser() != null)
                .filter(a -> a.getDate() != null && !a.getDate().isAfter(today))
                .forEach(a -> lastVisit.merge(a.getUser().getId(), a.getDate(), (x, y) -> x.isAfter(y) ? x : y));
        for (WalkInOrder o : walkInOrderRepository.findAll()) {
            if (o.getMember() == null || o.getCreatedAt() == null) continue;
            lastVisit.merge(o.getMember().getId(), o.getCreatedAt().toLocalDate(), (x, y) -> x.isAfter(y) ? x : y);
        }
        List<Long> ownerIds = wallets.stream().map(w -> w.getUser().getId()).toList();
        Map<Long, String> petNames = petRepository.findByOwnerIdIn(ownerIds).stream()
                .filter(p -> !p.isDeleted())
                .collect(Collectors.groupingBy(p -> p.getOwner().getId(),
                        Collectors.mapping(Pet::getName, Collectors.joining("、"))));

        List<CustomerAnalysisResponse.DormantMember> list = new ArrayList<>();
        for (Wallet w : wallets) {
            User u = byId.get(w.getUser().getId());
            LocalDate last = lastVisit.get(u.getId());
            if (last != null && last.isAfter(cutoff)) continue;
            list.add(new CustomerAnalysisResponse.DormantMember(u.getUsername(), u.getName(),
                    petNames.getOrDefault(u.getId(), ""), w.getBalance(), last));
        }
        list.sort(Comparator.comparingInt(CustomerAnalysisResponse.DormantMember::balance).reversed());
        return list;
    }

    private List<CustomerAnalysisResponse.ExpiringCard> expiringCards() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Taipei"));
        LocalDate until = today.plusDays(EXPIRING_DAYS);
        return walletRepository.findAll().stream()
                .filter(w -> w.getUser() != null && w.getCardTier() != null && w.getCardTier() != MemberCardTier.NONE)
                .filter(w -> w.getCardExpiresAt() != null && !w.getCardExpiresAt().isBefore(today)
                        && !w.getCardExpiresAt().isAfter(until))
                .sorted(Comparator.comparing(Wallet::getCardExpiresAt))
                .map(w -> new CustomerAnalysisResponse.ExpiringCard(w.getUser().getUsername(), w.getUser().getName(),
                        w.getCardTier().getLabel(), w.getCardExpiresAt()))
                .toList();
    }

    private String ageGroupOf(User c) {
        Integer age = c.getAge();
        if (age == null) return "未填寫";
        if (age < 20) return "20歲以下";
        if (age < 30) return "20-29歲";
        if (age < 40) return "30-39歲";
        if (age < 50) return "40-49歲";
        if (age < 60) return "50-59歲";
        return "60歲以上";
    }

    // 依指定分類函式統計人數，並依人數由多到少排序（「未填寫」固定排最後）
    private Map<String, Long> buildBreakdown(List<User> customers, Function<User, String> classifier) {
        Map<String, Long> counted = customers.stream()
                .collect(Collectors.groupingBy(classifier, Collectors.counting()));

        return counted.entrySet().stream()
                .sorted((a, b) -> {
                    if (a.getKey().equals("未填寫")) return 1;
                    if (b.getKey().equals("未填寫")) return -1;
                    return Long.compare(b.getValue(), a.getValue());
                })
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue,
                        (x, y) -> x, LinkedHashMap::new));
    }
}
