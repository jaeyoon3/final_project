package com.ssafy.enterprise.auth;

import java.time.Instant;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 토큰 원문 없이 로그아웃한 토큰의 식별자와 만료 시각만 저장한다. */
@Mapper
interface RevokedTokenMapper {

    @Insert("INSERT INTO revoked_access_tokens (token_id, expires_at) VALUES (#{tokenId}, #{expiresAt})")
    void revoke(@Param("tokenId") String tokenId, @Param("expiresAt") Instant expiresAt);

    @Delete("DELETE FROM revoked_access_tokens WHERE expires_at <= #{now}")
    void deleteExpired(Instant now);
}
