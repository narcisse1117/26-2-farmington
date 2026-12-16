package com.meonjeobom.account;

import com.meonjeobom.care.CareException;
import com.meonjeobom.care.CareService;
import com.meonjeobom.care.Household;
import com.meonjeobom.care.Person;
import com.meonjeobom.external.KakaoGeo;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 가족 연결: 자녀 가입 → 부모님 등록(연결 번호·초대 번호) → 부모님 앱 연결 / 형제 참여, 당번 가입.
 * DB에 저장하고, 서버가 켜질 때·새로 가입할 때 관제(CareService)에 가구로 올린다.
 */
@Service
@RequiredArgsConstructor
public class AccountService {
    private static final Set<String> HELPER_ROLES = Set.of("통장", "이웃");
    private static final String INVITE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // 헷갈리는 0·O·1·I 뺌

    private final SeniorRepo seniors;
    private final AccountRepo accounts;
    private final FamilyRepo family;
    private final CareService care;
    private final KakaoGeo geo;
    private final SecureRandom rnd = new SecureRandom();

    /** 서버가 켜지면 DB의 가입 가구를 관제에 올린다. 시연 초기화 때도 이 목록을 다시 읽는다 */
    @PostConstruct
    void loadIntoCare() {
        care.useRegistered(this::households, this::saveCallTimes);
    }

    // ---------- 자녀 ----------

    /** 가입 겸 로그인: 같은 번호면 기존 계정을 돌려준다 */
    @Transactional
    public Views.Guardian signupGuardian(String name, String phone) {
        String p = phone(phone);
        Account a = accounts.findByKindAndPhone(Account.Kind.GUARDIAN, p)
                .orElseGet(() -> accounts.save(new Account(Account.Kind.GUARDIAN, required(name, "이름"), p, null, null)));
        return guardianView(a);
    }

    /** 로그인: 이 번호로 가입한 자녀 */
    @Transactional(readOnly = true)
    public java.util.Optional<Long> guardianIdByPhone(String phone) {
        return accounts.findByKindAndPhone(Account.Kind.GUARDIAN, phone(phone)).map(Account::getId);
    }

    @Transactional(readOnly = true)
    public Views.Guardian guardian(long guardianId) { return guardianView(guardianAccount(guardianId)); }

    /** 부모님 등록. 연결 번호(부모님 앱에 입력)와 초대 번호(형제용)를 만든다 */
    @Transactional
    public Views.Parent registerParent(long guardianId, Views.ParentRequest req) {
        Account g = guardianAccount(guardianId);
        Senior.Using using = req.careService() == null ? Senior.Using.NONE : req.careService();
        if (using == Senior.Using.EQUIPMENT) {
            throw new CareException("응급안전안심 장비가 있는 가구는 그 서비스가 확인해요 (먼저봄 대상 아님)");
        }
        // 주소가 있으면 카카오로 좌표와 행정동을 찾는다 (관제 지도·가까운 응급실). 못 찾아도 가입은 된다
        java.util.Optional<KakaoGeo.Place> place = req.address() == null || req.address().isBlank()
                ? java.util.Optional.empty() : geo.find(req.address());
        if (req.dong() != null && req.dong().strip().length() > 30) throw new CareException("동 이름은 30자까지 넣을 수 있어요");
        if (req.address() != null && req.address().strip().length() > 60) throw new CareException("주소는 60자까지 넣을 수 있어요");
        if (req.relation() != null && req.relation().strip().length() > 10) throw new CareException("관계는 10자까지 넣을 수 있어요");
        if (req.title() != null && req.title().strip().length() > 10) throw new CareException("부르는 말은 10자까지 넣을 수 있어요");
        String dong = req.dong() != null && !req.dong().isBlank() ? req.dong().strip()
                : place.map(KakaoGeo.Place::dong).orElseThrow(() -> new CareException("사시는 동이나 집 주소를 넣어 주세요"));
        String address = req.address() == null || req.address().isBlank() ? dong : req.address().strip();
        String name = required(req.name(), "부모님 이름") + (req.title() == null || req.title().isBlank() ? "" : " " + req.title().strip());
        Senior fresh = new Senior(name, phone(req.phone()), dong, address, using, newLinkCode(), newInviteCode());
        place.ifPresent(p -> fresh.locate(p.lat(), p.lng()));
        Senior s = seniors.save(fresh);
        String relation = req.relation() == null || req.relation().isBlank() ? "자녀" : req.relation().strip();
        family.save(new FamilyLink(s.getId(), g.getId(), relation));
        care.register(s.getId(), s.getName(), s.getDong(), s.getAddress(), s.getPhone(),
                List.of(new Person(g.getId(), g.getName(), relation)), helperFor(dong).orElse(null), List.of(),
                s.getLat(), s.getLng());
        return parentView(s, relation);
    }

    /** 형제가 초대 번호로 같은 부모님에 참여 */
    @Transactional
    public Views.Parent joinFamily(long guardianId, String inviteCode, String relation) {
        Account g = guardianAccount(guardianId);
        Senior s = seniors.findByInviteCode(required(inviteCode, "초대 번호").toUpperCase())
                .orElseThrow(() -> new CareException("초대 번호가 맞지 않아요"));
        String rel = relation == null || relation.isBlank() ? "자녀" : relation.strip();
        if (!family.existsBySeniorIdAndGuardianId(s.getId(), g.getId())) {
            family.save(new FamilyLink(s.getId(), g.getId(), rel));
            care.addGuardian(s.getId(), new Person(g.getId(), g.getName(), rel));
        }
        return parentView(s, rel);
    }

    // ---------- 부모님 ----------

    /** 부모님 앱: 자녀가 알려 준 네 자리 입력 */
    @Transactional
    public Views.Linked linkParent(String code) {
        Senior s = seniors.findByLinkCode(required(code, "연결 번호").strip())
                .orElseThrow(() -> new CareException("연결 번호가 맞지 않아요"));
        // 연결 번호는 한 번만 쓴다. 이미 연결된 번호를 다른 폰이 쓰지 못하게 (폰을 바꾸면 자녀 앱에서 새 번호를 받는다)
        if (s.isLinked()) throw new CareException("이미 연결된 번호예요. 자녀 앱에서 새 연결 번호를 받아 주세요");
        s.markLinked();
        care.parentLinked(s.getId());
        return new Views.Linked(s.getId(), s.getName(), null);
    }

    /** 부모님 등록 해제 (DB): 가족 연결과 부모님 행을 지운다. 그 자녀가 연결된 부모님만 */
    @Transactional
    public void removeParent(long guardianId, long seniorId) {
        if (!family.existsBySeniorIdAndGuardianId(seniorId, guardianId)) throw new com.meonjeobom.security.Forbidden("이 자녀가 연결된 부모님이 아니에요");
        family.deleteAll(family.findBySeniorId(seniorId));
        seniors.deleteById(seniorId);
        care.unregister(seniorId);
    }

    /** 탈퇴 (DB): 계정을 지운다. 혼자였던 부모님은 지워야 할 부모님 번호로 돌려주고(데이터 정리는 부르는 쪽), 형제가 있으면 연결만 끊는다 */
    @Transactional
    public List<Long> deleteGuardian(long guardianId) {
        Account g = guardianAccount(guardianId);
        List<Long> alone = new java.util.ArrayList<>();
        for (FamilyLink l : family.findByGuardianId(g.getId())) {
            long sid = l.getSeniorId();
            if (family.findBySeniorId(sid).size() <= 1) {
                alone.add(sid);
                family.delete(l);
                seniors.deleteById(sid);
                care.unregister(sid);
            } else {
                family.delete(l);
                care.removeGuardian(sid, g.getId());
            }
        }
        accounts.delete(g);
        return alone;
    }

    /** 부모님 폰을 바꿨을 때: 새 연결 번호. 그 자녀가 연결된 부모님만 */
    @Transactional
    public Views.Parent newLinkCode(long guardianId, long seniorId) {
        Account g = guardianAccount(guardianId);
        FamilyLink link = family.findBySeniorId(seniorId).stream().filter(f -> f.getGuardianId().equals(g.getId())).findFirst()
                .orElseThrow(() -> new CareException("이 자녀가 연결된 부모님이 아니에요"));
        Senior s = seniors.findById(seniorId).orElseThrow(() -> new CareException("없는 부모님"));
        s.relink(newLinkCode());
        return parentView(s, link.getRelation());
    }

    // ---------- 당번 ----------

    /** 당번 가입 (같은 번호면 기존 계정). 그 동에서 당번이 없는 가구를 맡는다 */
    @Transactional
    public Views.Helper signupHelper(String name, String phone, String dong, String role) {
        String p = phone(phone);
        String r = role == null ? "이웃" : role.strip();
        if (!HELPER_ROLES.contains(r)) throw new CareException("role은 통장 또는 이웃");
        Account a = accounts.findByKindAndPhone(Account.Kind.HELPER, p)
                .orElseGet(() -> accounts.save(new Account(Account.Kind.HELPER, required(name, "이름"), p, r, required(dong, "맡은 동"))));
        int n = care.assignHelper(a.getDong(), new Person(a.getId(), a.getName(), a.getRole()));
        return new Views.Helper(a.getId(), a.getName(), a.getRole(), a.getDong(), n);
    }

    // ---------- 관제에 올릴 가구 ----------

    @Transactional(readOnly = true)
    public List<Household> households() {
        return seniors.findAll().stream().map(s -> {
            List<Person> gs = family.findBySeniorId(s.getId()).stream()
                    .map(f -> accounts.findById(f.getGuardianId())
                            .map(a -> new Person(a.getId(), a.getName(), f.getRelation())).orElse(null))
                    .filter(java.util.Objects::nonNull).toList();
            return new Household(s.getId(), s.getName(), s.getDong(), s.getAddress(), gs,
                    helperFor(s.getDong()).orElse(null), s.getCallTimes()).withPhone(s.getPhone()).at(s.getLat(), s.getLng());
        }).toList();
    }

    /** 자녀 앱에서 안부전화 시간을 바꾸면 저장 (시연 가구는 DB에 없어서 건너뜀) */
    @Transactional
    public void saveCallTimes(long seniorId, List<String> times) {
        seniors.findById(seniorId).ifPresent(s -> {
            s.setCallTimes(String.join(",", times));
            seniors.save(s);
        });
    }

    // ---------- 도우미 ----------

    private Optional<Person> helperFor(String dong) {
        return accounts.findByKindAndDong(Account.Kind.HELPER, dong).stream().findFirst()
                .map(a -> new Person(a.getId(), a.getName(), a.getRole()));
    }

    private Account guardianAccount(long id) {
        return accounts.findById(id).filter(a -> a.getKind() == Account.Kind.GUARDIAN)
                .orElseThrow(() -> new CareException("없는 자녀 계정: " + id));
    }

    private Views.Guardian guardianView(Account a) {
        List<Views.Parent> ps = family.findByGuardianId(a.getId()).stream()
                .map(f -> seniors.findById(f.getSeniorId()).map(s -> parentView(s, f.getRelation())).orElse(null))
                .filter(java.util.Objects::nonNull).toList();
        return new Views.Guardian(a.getId(), a.getName(), ps);
    }

    private Views.Parent parentView(Senior s, String relation) {
        List<String> times = s.getCallTimes().isBlank() ? List.of() : Arrays.asList(s.getCallTimes().split(","));
        String status;
        try { status = care.parentStatus(s.getId()).status(); } catch (CareException e) { status = "확인 전"; }
        return new Views.Parent(s.getId(), s.getName(), s.getDong(), s.getAddress(), relation, s.isLinked(),
                s.getLinkCode(), s.getInviteCode(), s.getCareService().name(), times, status);
    }

    private String newLinkCode() {
        for (int i = 0; i < 50; i++) {
            String c = String.valueOf(1000 + rnd.nextInt(9000));
            if (!seniors.existsByLinkCode(c)) return c;
        }
        throw new CareException("연결 번호를 만들지 못했어요. 다시 시도해 주세요");
    }

    private String newInviteCode() {
        for (int i = 0; i < 50; i++) {
            StringBuilder b = new StringBuilder();
            for (int k = 0; k < 6; k++) b.append(INVITE_CHARS.charAt(rnd.nextInt(INVITE_CHARS.length())));
            if (!seniors.existsByInviteCode(b.toString())) return b.toString();
        }
        throw new CareException("초대 번호를 만들지 못했어요. 다시 시도해 주세요");
    }

    /** 숫자만 남기고 010으로 시작하는 휴대폰 번호인지 본다 */
    static String phone(String raw) {
        String p = raw == null ? "" : raw.replaceAll("\\D", "");
        if (!p.matches("01\\d{8,9}")) throw new CareException("휴대폰 번호를 확인해 주세요 (예: 010-1234-5678)");
        return p;
    }

    private static String required(String v, String what) {
        if (v == null || v.isBlank()) throw new CareException(what + "을(를) 입력해 주세요");
        if (v.strip().length() > 20) throw new CareException(what + "은(는) 20자까지 넣을 수 있어요");
        return v.strip();
    }
}
