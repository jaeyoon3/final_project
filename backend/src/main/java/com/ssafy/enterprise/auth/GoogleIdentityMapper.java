package com.ssafy.enterprise.auth;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface GoogleIdentityMapper {
    @Select("SELECT COUNT(*) > 0 FROM google_identities WHERE user_id = #{userId}")
    boolean linked(long userId);

    @Select("SELECT user_id FROM google_identities WHERE google_subject = #{subject}")
    Long owner(String subject);

    // Reject a deactivation or password reset that happened while verifying the Google signature.
    @Insert("""
            INSERT INTO google_identities (google_subject, user_id)
            SELECT #{subject}, user_id FROM users
            WHERE user_id = #{userId} AND token_version = #{version} AND deactivated_at IS NULL
            """)
    int link(@Param("subject") String subject, @Param("userId") long userId, @Param("version") long version);
}
