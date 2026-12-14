package com.ssafy.enterprise.guide.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface GuideMapper {

    boolean applicationExists(Long applicationId);

    Long lockApplication(Long applicationId);

    Long lockOwnedApplicationDocument(@Param("applicationId") long applicationId, @Param("documentId") long documentId,
                                     @Param("ownerId") long ownerId);

    GuideRecord findByIdAndOwner(@Param("guideId") long guideId, @Param("ownerId") long ownerId);

    int insert(GuideRecord guide);

    GuideRecord findById(Long guideId);
}
