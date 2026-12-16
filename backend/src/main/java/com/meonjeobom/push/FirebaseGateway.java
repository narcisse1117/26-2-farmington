package com.meonjeobom.push;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseToken;
import com.google.firebase.messaging.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Firebase 서비스 계정 키(FIREBASE_CREDENTIALS = JSON 파일 경로)가 있으면 푸시(FCM)와 전화 인증 확인을 쓴다.
 * 키가 없거나 읽지 못하면 둘 다 꺼진다 (서버는 그대로 돈다). 키 내용은 로그에 남기지 않는다.
 */
@Slf4j
@Component
public class FirebaseGateway implements PushSender, PhoneTokenVerifier {
    private final FirebaseApp app;

    public FirebaseGateway(@Value("${firebase.credentials:}") String path) {
        FirebaseApp a = null;
        if (path != null && !path.isBlank()) {
            Path p = Path.of(path.strip());
            if (!Files.isReadable(p)) log.warn("Firebase 키 파일을 읽을 수 없어요 ({}) → 푸시·전화 인증 꺼짐", p.getFileName());
            else try (InputStream in = new FileInputStream(p.toFile())) {
                FirebaseOptions o = FirebaseOptions.builder().setCredentials(GoogleCredentials.fromStream(in)).build();
                a = FirebaseApp.getApps().stream().filter(x -> x.getName().equals("hamkke")).findFirst()
                        .orElseGet(() -> FirebaseApp.initializeApp(o, "hamkke"));
                log.info("Firebase 켜짐: 푸시·전화 인증");
            } catch (Exception e) {
                log.warn("Firebase 키를 쓰지 못함: {} → 푸시·전화 인증 꺼짐", e.getClass().getSimpleName());
            }
        }
        this.app = a;
    }

    @Override
    public boolean enabled() { return app != null; }

    @Override
    public List<String> send(List<String> tokens, Push push) {
        List<String> dead = new ArrayList<>();
        if (app == null || tokens.isEmpty()) return dead;
        for (int from = 0; from < tokens.size(); from += 500) {
            List<String> part = tokens.subList(from, Math.min(tokens.size(), from + 500));
            MulticastMessage m = MulticastMessage.builder()
                    .addAllTokens(part)
                    .setNotification(Notification.builder().setTitle(push.title()).setBody(push.body()).build())
                    .putAllData(push.data())
                    .setAndroidConfig(AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH)
                            .setNotification(AndroidNotification.builder().setTag(push.tag()).setChannelId("incident").build()).build())
                    .build();
            try {
                BatchResponse r = FirebaseMessaging.getInstance(app).sendEachForMulticast(m);
                for (int i = 0; i < r.getResponses().size(); i++) {
                    SendResponse sr = r.getResponses().get(i);
                    if (!sr.isSuccessful() && sr.getException() != null) {
                        MessagingErrorCode c = sr.getException().getMessagingErrorCode();
                        if (c == MessagingErrorCode.UNREGISTERED || c == MessagingErrorCode.INVALID_ARGUMENT) dead.add(part.get(i));
                    }
                }
            } catch (FirebaseMessagingException e) {
                log.warn("푸시 보내기 실패: {}", e.getMessagingErrorCode());
            }
        }
        return dead;
    }

    @Override
    public Optional<String> verifiedPhone(String idToken) {
        if (app == null || idToken == null || idToken.isBlank()) return Optional.empty();
        try {
            FirebaseToken t = FirebaseAuth.getInstance(app).verifyIdToken(idToken, true);
            Object phone = t.getClaims().get("phone_number");
            return phone == null ? Optional.empty() : Optional.of(local(phone.toString()));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /** +821012345678 → 01012345678 */
    static String local(String e164) {
        String d = e164.replaceAll("\\D", "");
        return d.startsWith("82") ? "0" + d.substring(2) : d;
    }
}
