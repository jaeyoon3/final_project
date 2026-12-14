package com.ssafy.enterprise.auth;

import java.net.URI;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class PasswordResetMailService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetMailService.class);
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(100), Thread.ofPlatform().name("password-mail-", 1).factory());
    private final PasswordResetService resets;
    private final JavaMailSender sender;
    private final String from;
    private final URI resetUrl;
    private final boolean configured;

    PasswordResetMailService(PasswordResetService resets, JavaMailSender sender,
                             @Value("${spring.mail.host}") String host,
                             @Value("${app.auth.mail-from}") String from,
                             @Value("${app.auth.reset-url}") URI resetUrl) {
        this.resets = resets;
        this.sender = sender;
        this.from = from;
        this.resetUrl = resetUrl;
        this.configured = !host.isBlank() && !from.isBlank() && validLink(resetUrl);
    }

    void enqueue(String email) {
        if (!configured) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "재설정 메일 설정이 필요합니다.");
        }
        try {
            // 가입 여부에 따라 응답 시간이 달라지지 않도록 회원 조회부터 작업 큐에서 처리한다.
            workers.execute(() -> process(email));
        } catch (RejectedExecutionException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "잠시 후 다시 요청해 주세요.");
        }
    }

    private void process(String email) {
        try {
            resets.issue(email).ifPresent(this::send);
        } catch (RuntimeException exception) {
            // SMTP 예외 본문에는 수신자 주소나 메일 내용이 포함될 수 있다.
            log.error("비밀번호 재설정 처리 실패 ({})", exception.getClass().getSimpleName());
        }
    }

    private void send(PasswordResetService.Delivery delivery) {
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(delivery.email());
        message.setSubject("[취업지원 플랫폼] 비밀번호 재설정");
        // URL 조각(#)에 토큰을 담아 페이지를 요청할 때 서버의 접근 로그에 남지 않게 한다.
        message.setText("""
                아래 링크에서 새 비밀번호를 설정해 주세요.
                발급 후 %d분 동안 한 번만 사용할 수 있습니다.

                %s#token=%s

                직접 요청하지 않았다면 이 메일을 무시해 주세요.
                """.formatted(PasswordResetService.LINK_TTL.toMinutes(), resetUrl, delivery.token()));
        try {
            sender.send(message);
        } catch (MailException exception) {
            resets.discardUnsent(delivery.token());
            throw exception;
        }
    }

    private static boolean validLink(URI url) {
        // 발송 주소는 서버 설정에서만 읽고 로컬 개발 환경에서만 HTTP를 허용한다.
        if (url.getHost() == null || url.getFragment() != null || url.getUserInfo() != null) {
            return false;
        }
        boolean local = "localhost".equals(url.getHost()) || "127.0.0.1".equals(url.getHost());
        return "https".equals(url.getScheme()) || (local && "http".equals(url.getScheme()));
    }

    @PreDestroy
    void close() {
        workers.shutdown();
    }
}
