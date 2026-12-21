package com.ssafy.enterprise.auth;

import java.time.LocalDateTime;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface PasswordResetMapper {

    // 발급과 사용 모두 회원 행을 먼저 잠근다. 같은 회원의 여러 링크도 하나씩 처리한다.
    @Select("SELECT user_id, email FROM users WHERE email = #{email} AND deactivated_at IS NULL FOR UPDATE")
    Recipient lockRecipient(String email);

    @Select("SELECT user_id FROM users WHERE user_id = #{userId} AND deactivated_at IS NULL FOR UPDATE")
    Long lockActiveUser(long userId);

    @Delete("DELETE FROM password_reset WHERE user_id = #{userId} AND expires_at <= #{now}")
    void deleteExpired(@Param("userId") long userId, @Param("now") LocalDateTime now);

    @Select("SELECT COUNT(*) FROM password_reset WHERE user_id = #{userId}")
    int countRecent(long userId);

    @Insert("""
            INSERT INTO password_reset (token_hash, user_id, expires_at)
            VALUES (#{hash}, #{userId}, #{expiresAt})
            """)
    void insert(@Param("hash") byte[] hash, @Param("userId") long userId,
                @Param("expiresAt") LocalDateTime expiresAt);

    @Select("SELECT user_id FROM password_reset WHERE token_hash = #{hash}")
    Long findOwner(@Param("hash") byte[] hash);

    @Update("""
            UPDATE password_reset SET used_at = #{now}
            WHERE user_id = #{userId} AND token_hash = #{hash} AND used_at IS NULL AND expires_at > #{now}
            """)
    int consume(@Param("userId") long userId, @Param("hash") byte[] hash, @Param("now") LocalDateTime now);

    @Update("UPDATE password_reset SET used_at = #{now} WHERE user_id = #{userId} AND used_at IS NULL")
    void invalidateOthers(@Param("userId") long userId, @Param("now") LocalDateTime now);

    @Delete("DELETE FROM password_reset WHERE token_hash = #{hash} AND used_at IS NULL")
    void discardUnsent(@Param("hash") byte[] hash);

    record Recipient(long userId, String email) {
    }
}
