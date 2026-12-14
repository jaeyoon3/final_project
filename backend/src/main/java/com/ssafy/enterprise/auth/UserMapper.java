package com.ssafy.enterprise.auth;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 회원가입과 인증에 필요한 SQL을 실행하고 users 행을 자바 객체로 읽어오는 MyBatis 매퍼다. */
@Mapper
interface UserMapper {

    @Insert("""
            INSERT INTO users (email, password_hash, name)
            VALUES (#{email}, #{passwordHash}, #{name})
            """)
    void insert(@Param("email") String email, @Param("passwordHash") String passwordHash,
                @Param("name") String name);

    @Select("""
            SELECT user_id, email, name, password_hash, token_version
            FROM users WHERE email = #{email} AND deactivated_at IS NULL
            """)
    User findByEmail(String email);

    @Select("""
            SELECT user_id, email, name, password_hash, token_version
            FROM users WHERE user_id = #{userId} AND deactivated_at IS NULL
            """)
    User findById(long userId);

    @Update("UPDATE users SET name = #{name} WHERE user_id = #{userId} AND deactivated_at IS NULL")
    void updateName(@Param("userId") long userId, @Param("name") String name);

    // 연결된 문서와 지원 기록의 외래 키를 유지하기 위해 회원 행을 삭제하는 대신 비활성화를 기록한다.
    @Update("UPDATE users SET deactivated_at = CURRENT_TIMESTAMP WHERE user_id = #{userId} AND deactivated_at IS NULL")
    void deactivate(long userId);

    @Select("""
            SELECT COUNT(*) FROM users
            WHERE user_id = #{userId} AND deactivated_at IS NULL AND token_version = #{version}
              AND NOT EXISTS (SELECT 1 FROM revoked_access_tokens WHERE token_id = #{tokenId})
            """)
    int countActiveAccess(@Param("userId") long userId, @Param("tokenId") String tokenId,
                          @Param("version") long version);

    @Update("""
            UPDATE users SET password_hash = #{passwordHash}, token_version = token_version + 1
            WHERE user_id = #{userId} AND deactivated_at IS NULL
            """)
    int resetPassword(@Param("userId") long userId, @Param("passwordHash") String passwordHash);

    /** 로그인 검증에 해시가 필요한 내부 데이터다. API 응답으로 그대로 반환하면 안 된다. */
    record User(long userId, String email, String name, String passwordHash, long tokenVersion) {
    }
}
