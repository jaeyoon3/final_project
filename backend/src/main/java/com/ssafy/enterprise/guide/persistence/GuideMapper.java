package com.ssafy.enterprise.guide.persistence;

import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface GuideMapper {

    boolean applicationExists(Long applicationId);

    Long lockApplication(Long applicationId);

    int insert(GuideRecord guide);

    GuideRecord findById(Long guideId);
}
