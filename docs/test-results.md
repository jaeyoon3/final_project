# 통합 백엔드 테스트 결과

**12월 23일 · v0.35**　서버 434건과 Vue 325건이 모두 통과했다. [기업 이슈, 면접 질문과 첨삭 검증](72-issue-guide.md)에 실요청과 자동 테스트를 구분했다.

**12월 23일 · v0.34**　격리 MySQL을 사용한 백엔드 415건과 Vue 318건이 모두 통과했다. [재설정과 API 제목 검증](../backend/src/test/java/com/ssafy/enterprise/auth/PasswordResetApiTest.java), [헤더와 PDF 이름 검증](../frontend/tests/service-name.test.js)을 추가했다. 이전 결과는 해당 버전 기준이다.

**12월 23일 · v0.33**　[Spring Batch 검증](70-disclosure-batch.md)에서 신규 13건을 포함해 백엔드 414건과 프론트엔드 317건이 통과했다. 실패·오류·건너뜀은 0건이다. 팀 개발 서버와 MySQL 초기화·재실행 확인은 자동 테스트 합계에서 제외했다.

**12월 22일 · v0.32**　[AI 변화 감지와 공시 분석 검증](68-ai-disclosures.md)에서 백엔드 401건, 프론트엔드 317건과 일반·Pages 빌드가 통과했습니다. 아래 표는 계정·마이페이지 작업 당시의 테스트별 기록입니다.

## 12월 21일 계정·마이페이지 검증

**276건 통과 · 실패 0 · 오류 0 · 건너뜀 0**

2026년 12월 21일 TEAM-JJ 계정·마이페이지 작업본에서 Gradle 9.9.3의 `test compileTeamDevJava`를 실행했습니다. JDK 21.0.11과 격리 MySQL 8.0.37을 사용했습니다. Gradle의 테스트 시간은 54.168초입니다. 빌드와 DB 준비 시간은 포함하지 않습니다.

[재현 절차와 별도 HTTP 점검](verification.md) · [기능별 화면](features.md) · [프로젝트 홈](../README.md)

단위 테스트 177건과 통합 테스트 99건을 통과했습니다. 통합 테스트 중 12건은 격리 MySQL에서 실행했습니다. [세션 API 3건](../backend/src/test/java/com/ssafy/enterprise/auth/MemberSessionApiTest.java)과 [세션 처리 2건](../backend/src/test/java/com/ssafy/enterprise/auth/MemberSessionsTest.java)이 추가됐습니다. 기본 1시간 만료, 연장 시 토큰 교체, 비밀번호 변경 후 기존 로그인 무효화 등을 확인했습니다.

Vue 테스트 144건과 공시 수집 도구의 오프라인 테스트 18건은 [별도 검증](verification.md)에 기록했습니다. 이전에 LG CNS 지원 건으로 GMS `gpt-6.1-sol`을 3회 호출한 기록도 그 문서에서 확인할 수 있습니다.

<details>
<summary>이전 실행 · 지원 가이드 재분석과 문장 제안 추가 후 271건 통과</summary>

2026년 12월 21일 [TEAM-JJ 백엔드 커밋](https://github.com/jaeyoon3/final_project/commit/3e5b887a1214683885f0293040d2a7c4211caada)에서 39개 클래스의 테스트를 실행했습니다. Gradle의 테스트 시간은 50.948초였습니다. 단위 테스트 175건과 통합 테스트 96건을 합해 271건입니다. 통합 테스트 중 12건은 실제 MySQL에서 실행했습니다. 당시 추가한 15건은 같은 자료로 다시 분석하는 동작 2건, 문장 제안의 응답 형식과 참조 관계 9건, 한 번의 호출로 자기소개서와 이력서 문장을 받는 동작 1건, PDF 원문과 모의 자료 검증 3건입니다.

</details>

<details>
<summary>이전 실행 화면 · 공시 AI 해석 추가 전 227건 통과</summary>

![이전 Gradle 실행에서 227건이 통과한 화면](screens/151-final-tests.jpg)

</details>

JUnit XML에서 집계한 41개 클래스와 Gradle HTML의 성공 항목을 대조했습니다. 아래에서 클래스명을 누르면 테스트 코드가 열립니다. 같은 메서드를 서로 다른 입력으로 실행한 경우도 각각 한 건으로 셉니다. 대괄호 안의 숫자는 해당 메서드의 실행 순번과 총 횟수입니다. 입력값과 서버 로그는 제외했습니다.

## A 기업·공시 · 90건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [CompanySearchMapperTests](../backend/src/test/java/com/ssafy/enterprise/company/CompanySearchMapperTests.java) | 3 | 0 | 0 | 0 | 0.174 |
| [CompanySearchScrollTests](../backend/src/test/java/com/ssafy/enterprise/company/CompanySearchScrollTests.java) | 4 | 0 | 0 | 0 | 0.105 |
| [DartReportXmlTests](../backend/src/test/java/com/ssafy/enterprise/company/DartReportXmlTests.java) | 3 | 0 | 0 | 0 | 0.062 |
| [DisclosureCalendarTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureCalendarTests.java) | 10 | 0 | 0 | 0 | 0.344 |
| [DisclosureChangeTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureChangeTests.java) | 4 | 0 | 0 | 0 | 0.191 |
| [DisclosureDayTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureDayTests.java) | 8 | 0 | 0 | 0 | 0.429 |
| [DisclosureHighlightTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureHighlightTests.java) | 4 | 0 | 0 | 0 | 0.091 |
| [DisclosureInterpretationStoreTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureInterpretationStoreTests.java) | 3 | 0 | 0 | 0 | 0.084 |
| [DisclosureInterpretationTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureInterpretationTests.java) | 12 | 0 | 0 | 0 | 0.352 |
| [DisclosureUpdateTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureUpdateTests.java) | 14 | 0 | 0 | 0 | 0.092 |
| [EquityExcludedMarketTests](../backend/src/test/java/com/ssafy/enterprise/company/EquityExcludedMarketTests.java) | 5 | 0 | 0 | 0 | 0.063 |
| [GuideDisclosureEvidenceTest](../backend/src/test/java/com/ssafy/enterprise/company/GuideDisclosureEvidenceTest.java) | 4 | 0 | 0 | 0 | 0.026 |
| [MarketActivityTests](../backend/src/test/java/com/ssafy/enterprise/company/MarketActivityTests.java) | 6 | 0 | 0 | 0 | 0.179 |
| [MarketDisclosureTests](../backend/src/test/java/com/ssafy/enterprise/company/MarketDisclosureTests.java) | 5 | 0 | 0 | 0 | 0.112 |
| [ResearchChangesTests](../backend/src/test/java/com/ssafy/enterprise/company/ResearchChangesTests.java) | 5 | 0 | 0 | 0 | 0.094 |

<details>
<summary>A 기업·공시 개별 테스트 90건 펼치기</summary>

**CompanySearchMapperTests**

- 001 · 통과 · `eightDigitsMatchOnlyTheExactCodeEvenIfANumericNameAlsoMatches()`
- 002 · 통과 · `partialAndLongerNumbersStillMatchNamesButNeverPartialCodes()`
- 003 · 통과 · `regionFilterAppliesToExactCodeInBothPagingModes()`

**CompanySearchScrollTests**

- 004 · 통과 · `aCursorFromAnotherSearchOrPageSizeIsRejectedBeforeQuerying()`
- 005 · 통과 · `anExactlyFullFinalPageAndAnEmptyPageHaveNoContinuation()`
- 006 · 통과 · `continuationUsesLastReturnedSortKeyWithoutReloadingTheBoundaryRow()`
- 007 · 통과 · `cursorWithMaximumLengthCompanyNameFitsThePublishedLimit()`

**DartReportXmlTests**

- 008 · 통과 · `preservesOriginalReportAndRebuildsOnlyBusinessEvidenceFromStoredXml()`
- 009 · 통과 · `rejectsAReportWhenOnlyTheAuditSectionHasText()`
- 010 · 통과 · `reportsDartStatusWhenTheDocumentEndpointReturnsNoFiling()`

**DisclosureCalendarTests**

- 011 · 통과 · `disallowsMissingKeyAndYearsOutsideTheSeoulWindow()`
- 012 · 통과 · `equityFiltersUseTheOfficialCategoryAndExchangeDetailAndDoNotDoubleCount()`
- 013 · 통과 · `failedCheckLeavesGetIntactAndLimitsOnlyTheFailedCompanyAndYear()`
- 014 · 통과 · `failureIsSanitizedAndNotCachedAndSuccessfulCalendarExpiresAt24Hours()`
- 015 · 통과 · `manualCheckBypassesOrdinaryCacheAndReusesOnlyCheckedResultsForOneMinute()`
- 016 · 통과 · `manualCheckUsesTheSameSeoulYearWindowAndNeedsAKey()`
- 017 · 통과 · `noDataOnlyCountsAsEmptyOnFirstPageAndInvalidListsFailClosed()`
- 018 · 통과 · `requestsAllCategoriesAndFollowsPagesWithoutDuplicatingReceipts()`
- 019 · 통과 · `simultaneousChecksShareOneFetchAndReadersKeepTheLastSuccessUntilPublication()`
- 020 · 통과 · `simultaneousReadersShareOneSuccessfulFetch()`

**DisclosureChangeTests**

- 021 · 통과 · `missingSecondFilingRequiresNoDownload()`
- 022 · 통과 · `noDifferenceOrAmbiguousSentencesDoNotProduceAClaim()`
- 023 · 통과 · `selectsLatestTwoIncludingCorrectionAndReusesTheirVerifiedQuotes()`
- 024 · 통과 · `supplierFailureIsNotReportedAsNoChangeOrCached()`

**DisclosureDayTests**

- 025 · 통과 · `allowsTenThousandRawFilingsAndRejectsLargerDaysOnTheFirstRead()`
- 026 · 통과 · `busyDayCollectsAll61PagesBeforeFilteringEquity()`
- 027 · 통과 · `emptyDayAndTodayCacheUseSeparateDeadlinesIncludingMidnight()`
- 028 · 통과 · `filtersBeforePagingAndSharesTheEntireDayAcrossPages()`
- 029 · 통과 · `partialOrInconsistentListsAreNeitherCachedNorExposedAsZero()`
- 030 · 통과 · `sameDayJoinsOwnerAndThirdDistinctDateIsLimited()`
- 031 · 통과 · `timeoutOrTransportFailureDoesNotExposeSensitiveDetails()`
- 032 · 통과 · `validatesRangePageAndKeyBeforeReadingTheProvider()`

**DisclosureHighlightTests**

- 033 · 통과 · `plannedAndStartedProductsMustUseExactlyTheSameProcess()`
- 034 · 통과 · `readsTableAndSectionWithoutChangingLegacyEvidenceAndReturnsTechOnlyChanges()`
- 035 · 통과 · `refusesDifferentModelsSectionsAndUncertainStages()`
- 036 · 통과 · `repeatedCloudMentionOrOtherDivisionCannotBeReportedAsNew()`

**DisclosureInterpretationStoreTests**

- 037 · 통과 · `newReceiptModelPromptCompanyOrPassageDoesNotReusePreviousResult()`
- 038 · 통과 · `readsPersistedAnswerWithOriginalSourcesAndKeepsFirstSuccess()`
- 039 · 통과 · `rejectsUnknownSourcesDuplicateItemsAndCorruptRowsWithoutTreatingThemAsCacheMisses()`

**DisclosureInterpretationTests**

- 040 · 통과 · `blankCompanyModelUsesSolAndExplicitOverrideReadsItsOwnCacheKey()`
- 041 · 통과 · `databaseReadFailureCannotTriggerDuplicateSpend()`
- 042 · 통과 · `fiveUncachedCallsLimitOnlyThatUserAndDoNotBlockCacheHits()`
- 043 · 통과 · `missingEvidenceIsNotSentForInterpretation()`
- 044 · 통과 · `noUsefulAnswerIsNotCachedAndRequiresAnExplicitRetry()`
- 045 · 통과 · `publicLookupNeverGeneratesAndNewProcessCanReadSavedResult()`
- 046 · 통과 · `rejectsUnknownOrDuplicateEvidenceIdsAndMalformedResponses()`
- 047 · 통과 · `serverSuppliesTheOriginalTopicAndBothQuotesAndReusesThePublicResultAcrossUsers()`
- 048 · 통과 · `stalePairCannotSpendCreditsOrReturnAnOldCachedInterpretation()`
- 049 · 통과 · `twoConcurrentUsersOnlyGenerateOneInterpretation()`
- 050 · 통과 · `unauthenticatedAndMalformedRequestsNeverReachTheProvider()`
- 051 · 통과 · `widerComparisonKeepsTheOldestAndLatestReceiptsTogether()`

**DisclosureUpdateTests**

- 052 · 통과 · `emptySelectedYearNeverPresentsPriorYearAsCurrent()`
- 053 · 통과 · `enoughCurrentChangesNeedNoEarlierDownloadOrCalendar()`
- 054 · 통과 · `existingMetricsDoNotRepeatAsWiderMetrics()`
- 055 · 통과 · `extraDownloadFailurePreservesLatestAndDoesNotTryOtherYears()`
- 056 · 통과 · `immediateMetricsDoNotHideAThirdToLatestTechnicalChange()`
- 057 · 통과 · `interestsNeverQuoteAFormerReportAsCurrent()`
- 058 · 통과 · `modelOmissionChecksAllParagraphsEvenLongOrReformattedOnes()`
- 059 · 통과 · `numericWiderComparisonRequiresAnEmptyImmediateComparison()`
- 060 · 통과 · `oneEarlierPairOnlyFillsMissingHighlightsAndCountsDoNotUseASlot()`
- 061 · 통과 · `oneFilingUsesPriorYearAndReturnsEarlierUpdatesEvenWhenLatestHasNoMatch()`
- 062 · 통과 · `productListRequiresRetainedSeriesAndOrder()`
- 063 · 통과 · `sentenceInsertionAndOmissionKeepQuotesOnTheCorrectSide()`
- 064 · 통과 · `twoCurrentHighlightsLeaveOneEarlierSlotAndNoWiderComparison()`
- 065 · 통과 · `unchangedTechnicalParagraphRemainsACurrentInterestWithoutAChangeClaim()`

**EquityExcludedMarketTests**

- 066 · 통과 · `classificationFailureNeverFallsBackToUnfilteredValuesOrBlocksTheOriginalView()`
- 067 · 통과 · `filteredAndOriginalWindowsUseIndependentCaches()`
- 068 · 통과 · `onlyEquityCanProduceAnEmptyResultAndNoDataSkipsBothCategoryRequests()`
- 069 · 통과 · `rejectsMismatchedReceiptsAndAChangingCurrentDay()`
- 070 · 통과 · `unionOfBothCategoriesIsRemovedOnceAndPreviewContinuesToNextMarketPage()`

**GuideDisclosureEvidenceTest**

- 071 · 통과 · `acceptsTheSelectedWiderPairWithoutIncludingTheIntermediateFiling()`
- 072 · 통과 · `doesNotLeakAnotherFilingsPassageWhenOnlyTheLatestIsSelected()`
- 073 · 통과 · `preservesVerifiedTitlesOnComparisonFailureAndNeverInventsUnavailableEvidence()`
- 074 · 통과 · `usesIssuerCalendarInSelectionOrderAndOnlyQuotesSelectedPairs()`

**MarketActivityTests**

- 075 · 통과 · `aStalledProviderIsInterruptedAndRateLimited()`
- 076 · 통과 · `inclusiveSeoulBoundsAndKeyAreCheckedBeforeFetching()`
- 077 · 통과 · `readsOneMarketPageAndOnlyPaginatesTheTwoExcludedFeeds()`
- 078 · 통과 · `rejectsChangedTodayAndDoesNotTurnFailedRangesIntoZeros()`
- 079 · 통과 · `reusesOverlappingDatesAndRefreshesTodayAtTenMinutesAndMidnight()`
- 080 · 통과 · `threeWorkersShareOverlappingRequestsAcrossUsers()`

**MarketDisclosureTests**

- 081 · 통과 · `cachesDaysSeparatelyAndRefreshesThePreviouslyPartialDayAtMidnight()`
- 082 · 통과 · `concurrentReadersShareFourWorkersAndOneWindow()`
- 083 · 통과 · `missingKeyUpstreamFailureAndCooldownNeverReturnInventedZeros()`
- 084 · 통과 · `singleDateNoCorpFilterUsesTotalAndOnlyFirstTenFilings()`
- 085 · 통과 · `timeoutFailsTheWholeWindow()`

**ResearchChangesTests**

- 086 · 통과 · `addedAndRemovedBulletsQuoteOnlyTheCorrespondingResearchRow()`
- 087 · 통과 · `extraResearchEvidenceDoesNotExpandTheDefaultDatabasePassages()`
- 088 · 통과 · `formattingAloneOrAnUnrelatedHeadingDoesNotEstablishAChange()`
- 089 · 통과 · `pairsNumberedResearchDescriptionsAcrossSeparateAndInlineParagraphs()`
- 090 · 통과 · `reorderingAndPunctuationAreIgnoredAndOneSharedBulletIsInsufficient()`

</details>

## B 인증·문서 · 19건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [GoogleAuthApiTest](../backend/src/test/java/com/ssafy/enterprise/auth/GoogleAuthApiTest.java) | 2 | 0 | 0 | 0 | 5.922 |
| [GoogleIdentityVerifierTest](../backend/src/test/java/com/ssafy/enterprise/auth/GoogleIdentityVerifierTest.java) | 3 | 0 | 0 | 0 | 0.589 |
| [MemberSessionApiTest](../backend/src/test/java/com/ssafy/enterprise/auth/MemberSessionApiTest.java) | 3 | 0 | 0 | 0 | 3.55 |
| [MemberSessionsTest](../backend/src/test/java/com/ssafy/enterprise/auth/MemberSessionsTest.java) | 2 | 0 | 0 | 0 | 0.557 |
| [PasswordResetApiTest](../backend/src/test/java/com/ssafy/enterprise/auth/PasswordResetApiTest.java) | 5 | 0 | 0 | 0 | 3.683 |
| [DocumentApiTest](../backend/src/test/java/com/ssafy/enterprise/document/DocumentApiTest.java) | 2 | 0 | 0 | 0 | 2.261 |
| [DocumentFileServiceTests](../backend/src/test/java/com/ssafy/enterprise/document/DocumentFileServiceTests.java) | 2 | 0 | 0 | 0 | 0.172 |

<details>
<summary>B 인증·문서 개별 테스트 19건 펼치기</summary>

**GoogleAuthApiTest**

- 091 · 통과 · `requiresHeaderAndBrowserCookie()`
- 092 · 통과 · `sameEmailDoesNotLinkWithoutPasswordAndBearerAndGoogleCannotChangeOwner()`

**GoogleIdentityVerifierTest**

- 093 · 통과 · `checksSignatureIssuerAudienceAuthorizedPartyTimeSubjectEmailAndNonce()`
- 094 · 통과 · `expiresReplacesAndConsumesChallenges()`
- 095 · 통과 · `noClientIdDisablesTheExchange()`

**MemberSessionApiTest**

- 096 · 통과 · `refusesEvenJustExpiredTokensInsteadOfApplyingClockSkewToRenewal()`
- 097 · 통과 · `requiresTheCurrentPasswordAndInvalidatesOnlyTheOwnersTokensAndResetLinks()`
- 098 · 통과 · `rotatesOnlyTheCallingSessionAndExposesExactExpirationAcrossReloads()`

**MemberSessionsTest**

- 099 · 통과 · `appliesTheConfiguredLifetimeAndDoesNotExposeTheHash()`
- 100 · 통과 · `rejectsAStaleLoginAfterWaitingForTheMemberLock()`

**PasswordResetApiTest**

- 101 · 통과 · `changesPasswordOnceAndRevokesEverySessionForOnlyThisMember()`
- 102 · 통과 · `concurrentSubmissionsCanOnlyChangePasswordOnce()`
- 103 · 통과 · `invalidPasswordDoesNotConsumeTheLink()`
- 104 · 통과 · `limitsMailPerAccount()`
- 105 · 통과 · `rejectsInvalidExpiredAndDeactivatedLinksWithoutChangingPassword()`

**DocumentApiTest**

- 106 · 통과 · `savesRealUploadForAuthenticatedOwnerAndHidesItFromOtherAccount()`
- 107 · 통과 · `updatesProfileRevokesOneTokenAndBlocksAllAccessAfterDeactivation()`

**DocumentFileServiceTests**

- 108 · 통과 · `rejectsDamagedOrOversizeCopiesBeforeReturningBytes()`
- 109 · 통과 · `rejectsRelativeAndAbsolutePathsOutsideTheConfiguredStorage()`

</details>

## C 지원 건 · 12건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [ApplicationApiTest](../backend/src/test/java/com/ssafy/enterprise/application/ApplicationApiTest.java) | 4 | 0 | 0 | 0 | 4.43 |
| [ApplicationGuideControllerTest](../backend/src/test/java/com/ssafy/enterprise/application/ApplicationGuideControllerTest.java) | 8 | 0 | 0 | 0 | 1.099 |

<details>
<summary>C 지원 건 개별 테스트 12건 펼치기</summary>

**ApplicationApiTest**

- 110 · 통과 · `comparesStoredDocumentIdsByValueAndOnlyForTheirOwner()`
- 111 · 통과 · `keepsMultipleFilingsAndPersonalTopicsPerRevisionAndReusesTheSamePdf()`
- 112 · 통과 · `ownerCanCreateReviseReadAndDeleteWithVersionHistory()`
- 113 · 통과 · `rejectsInvalidContextOnCreateAndUpdateWithoutChangingExistingInput()`

**ApplicationGuideControllerTest**

- 114 · 통과 · `doesNotPublishWhenInputChangedDuringGeneration()`
- 115 · 통과 · `forceRegenerateCreatesANewGuideWithoutReadingOrReplacingAnExistingGuide()`
- 116 · 통과 · `generatesWithServerInputAndChecksSnapshotBeforeSaving()`
- 117 · 통과 · `keepsUnverifiedTitlesOutOfCompanyFactsAndReportsTheMissingCount()`
- 118 · 통과 · `missingOrFalseForceRegenerateStillReusesExistingGuides()`
- 119 · 통과 · `noExternalLookupsForAnotherMembersApplication()`
- 120 · 통과 · `onlyPassesSavedApplicationInterestsAsSeparateMemberInput()`
- 121 · 통과 · `reusesOnlyAnOwnedGuideWithoutCallingTheModelOrSavingAgain()`

</details>

## D 가이드 · 154건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [GmsConnectionServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GmsConnectionServiceTests.java) | 2 | 0 | 0 | 0 | 3.266 |
| [GuideAiResultParserTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideAiResultParserTests.java) | 21 | 0 | 0 | 0 | 0.156 |
| [GuideCreationServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideCreationServiceTests.java) | 6 | 0 | 0 | 0 | 0.021 |
| [GuideDemoConfigurationTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideDemoConfigurationTests.java) | 3 | 0 | 0 | 0 | 0.16 |
| [GuideGenerationServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideGenerationServiceTests.java) | 15 | 0 | 0 | 0 | 3.051 |
| [GuideResultValidatorTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideResultValidatorTests.java) | 24 | 0 | 0 | 0 | 0.059 |
| [LinkedGuideDocumentTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/LinkedGuideDocumentTests.java) | 4 | 0 | 0 | 0 | 1.136 |
| [LocalPdfLoaderTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/LocalPdfLoaderTests.java) | 5 | 0 | 0 | 0 | 0.098 |
| [WritingSuggestionVerifierTest](../backend/src/test/java/com/ssafy/enterprise/guide/ai/WritingSuggestionVerifierTest.java) | 3 | 0 | 0 | 0 | 0.055 |
| [GuideApiIntegrationTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideApiIntegrationTests.java) | 5 | 0 | 0 | 0 | 4.146 |
| [GuideControllerTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideControllerTests.java) | 33 | 0 | 0 | 0 | 1.6 |
| [GuideQueryControllerTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideQueryControllerTests.java) | 7 | 0 | 0 | 0 | 0.628 |
| [GuideGenerationInputTests](../backend/src/test/java/com/ssafy/enterprise/guide/dto/GuideGenerationInputTests.java) | 3 | 0 | 0 | 0 | 0.013 |
| [GuidePersistenceMySqlTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuidePersistenceMySqlTests.java) | 7 | 0 | 0 | 0 | 1.006 |
| [GuidePersistenceServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuidePersistenceServiceTests.java) | 2 | 0 | 0 | 0 | 0.186 |
| [GuideQueryServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuideQueryServiceTests.java) | 14 | 0 | 0 | 0 | 0.02 |

<details>
<summary>D 가이드 개별 테스트 154건 펼치기</summary>

**GmsConnectionServiceTests**

- 122 · 통과 · `doesNotAutomaticallyRetryFailedConnectionCheck()`
- 123 · 통과 · `sendsResponsesRequestThroughSpringAiAndReadsText()`

**GuideAiResultParserTests**

- 124 · 통과 · `parsesCompleteTypedGuide()`
- 125 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [1/20]`
- 126 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [2/20]`
- 127 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [3/20]`
- 128 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [4/20]`
- 129 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [5/20]`
- 130 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [6/20]`
- 131 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [7/20]`
- 132 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [8/20]`
- 133 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [9/20]`
- 134 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [10/20]`
- 135 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [11/20]`
- 136 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [12/20]`
- 137 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [13/20]`
- 138 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [14/20]`
- 139 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [15/20]`
- 140 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [16/20]`
- 141 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [17/20]`
- 142 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [18/20]`
- 143 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [19/20]`
- 144 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [20/20]`

**GuideCreationServiceTests**

- 145 · 통과 · `checksApplicationThenGeneratesAndSaves()`
- 146 · 통과 · `doesNotGenerateIfApplicationDoesNotExist()`
- 147 · 통과 · `doesNotSaveIfGenerationFailsValidation()`
- 148 · 통과 · `failsBeforeAiWhenDatabaseModeIsNotConfigured()`
- 149 · 통과 · `hidesTransactionFailureDetails()`
- 150 · 통과 · `keepsFileOnlyModeWithoutDatabase()`

**GuideDemoConfigurationTests**

- 151 · 통과 · `httpProfileKeepsWebServerRunningAndEnablesPersistenceWithoutCliRunner()`
- 152 · 통과 · `pdfDemoKeepsItsOwnTimeoutWhenGmsProfileIsIncluded()`
- 153 · 통과 · `teamPreviewEnablesSavedGuidesWithSolAndIndependentCompanyModel()`

**GuideGenerationServiceTests**

- 154 · 통과 · `doesNotCreateOrOverwriteResultFileWhenGenerationIsInvalid(boolean) [1/2]`
- 155 · 통과 · `doesNotCreateOrOverwriteResultFileWhenGenerationIsInvalid(boolean) [2/2]`
- 156 · 통과 · `refusesPdfOutsideStorageBeforeCallingAi()`
- 157 · 통과 · `rejectsCitationToAnUnavailableChangeSummary()`
- 158 · 통과 · `rejectsIncompleteResponseEvenIfItsJsonLooksValid()`
- 159 · 통과 · `rejectsInventedCitationReference()`
- 160 · 통과 · `rejectsNonexistentPageReturnedByAi()`
- 161 · 통과 · `rejectsSelectedPageBeforeCallingAi()`
- 162 · 통과 · `reportsProviderFailureWithoutRetryOrLeakingItsBody()`
- 163 · 통과 · `returnsBothWritingSuggestionsFromOneCallOnlyAfterMatchingThePdfPage()`
- 164 · 통과 · `sendsPdfBytesAndRequestedContextWithStructuredOutputThroughSpringAi()`
- 165 · 통과 · `sendsVerifiedReportAndMemberNotesSeparatelyAndHashesAllGenerationInputs()`
- 166 · 통과 · `treatsMissingOrEmptyReportTextsAsNoCompanyData()`
- 167 · 통과 · `usesChangeSummaryWhenSummaryIsBlank()`
- 168 · 통과 · `usesSummaryWhenChangeSummaryIsMissing()`

**GuideResultValidatorTests**

- 169 · 통과 · `acceptsLastActualPage()`
- 170 · 통과 · `rejectsBrokenPageOrReference(String, String) [1/22]`
- 171 · 통과 · `rejectsBrokenPageOrReference(String, String) [2/22]`
- 172 · 통과 · `rejectsBrokenPageOrReference(String, String) [3/22]`
- 173 · 통과 · `rejectsBrokenPageOrReference(String, String) [4/22]`
- 174 · 통과 · `rejectsBrokenPageOrReference(String, String) [5/22]`
- 175 · 통과 · `rejectsBrokenPageOrReference(String, String) [6/22]`
- 176 · 통과 · `rejectsBrokenPageOrReference(String, String) [7/22]`
- 177 · 통과 · `rejectsBrokenPageOrReference(String, String) [8/22]`
- 178 · 통과 · `rejectsBrokenPageOrReference(String, String) [9/22]`
- 179 · 통과 · `rejectsBrokenPageOrReference(String, String) [10/22]`
- 180 · 통과 · `rejectsBrokenPageOrReference(String, String) [11/22]`
- 181 · 통과 · `rejectsBrokenPageOrReference(String, String) [12/22]`
- 182 · 통과 · `rejectsBrokenPageOrReference(String, String) [13/22]`
- 183 · 통과 · `rejectsBrokenPageOrReference(String, String) [14/22]`
- 184 · 통과 · `rejectsBrokenPageOrReference(String, String) [15/22]`
- 185 · 통과 · `rejectsBrokenPageOrReference(String, String) [16/22]`
- 186 · 통과 · `rejectsBrokenPageOrReference(String, String) [17/22]`
- 187 · 통과 · `rejectsBrokenPageOrReference(String, String) [18/22]`
- 188 · 통과 · `rejectsBrokenPageOrReference(String, String) [19/22]`
- 189 · 통과 · `rejectsBrokenPageOrReference(String, String) [20/22]`
- 190 · 통과 · `rejectsBrokenPageOrReference(String, String) [21/22]`
- 191 · 통과 · `rejectsBrokenPageOrReference(String, String) [22/22]`
- 192 · 통과 · `rejectsCitationOutsideSelectedPageEvenIfItExistsInPdf()`

**LinkedGuideDocumentTests**

- 193 · 통과 · `ignoresStaleClientFilenameAndPath()`
- 194 · 통과 · `readsStoredBytesAndOriginalDisplayNameUsingOnlyIds()`
- 195 · 통과 · `requiresBothApplicationLinkAndSameOwner()`
- 196 · 통과 · `storedFileMustBeInsideUploadDirectory()`

**LocalPdfLoaderTests**

- 197 · 통과 · `countsPagesAndPreservesOriginalPdfBytes()`
- 198 · 통과 · `rejectsBrokenPdfEvenIfItStartsWithPdfHeader()`
- 199 · 통과 · `rejectsPasswordProtectedPdf()`
- 200 · 통과 · `rejectsPdfWithoutPages()`
- 201 · 통과 · `rejectsSelectedPageBeyondActualPageCount()`

**WritingSuggestionVerifierTest**

- 202 · 통과 · `checksTheCitedPageNotJustTheDocumentAndIgnoresLayoutSpacing()`
- 203 · 통과 · `excludesUncitedNumbersIncludingPercentagesCalculatedByTheModel()`
- 204 · 통과 · `respectsTheFirstPageSampleNoticeForEveryPage()`

**GuideApiIntegrationTests**

- 205 · 통과 · `http201MeansActualGuideWasSavedWithApplicationAndCompletionTime()`
- 206 · 통과 · `invalidAiResultReturns502AndCreatesNoDatabaseRow()`
- 207 · 통과 · `invalidGuideIdReturns400WithoutCallingAi()`
- 208 · 통과 · `missingGuideReturns404WithoutCallingAi()`
- 209 · 통과 · `pathMismatchReturns400WithoutAiOrDatabaseInsert()`

**GuideControllerTests**

- 210 · 통과 · `doesNotReturnCreatedForAnUnsavedGuide()`
- 211 · 통과 · `hidesUnexpectedExceptionDetails()`
- 212 · 통과 · `mapsServiceErrorsToHttp(String, int) [1/7]`
- 213 · 통과 · `mapsServiceErrorsToHttp(String, int) [2/7]`
- 214 · 통과 · `mapsServiceErrorsToHttp(String, int) [3/7]`
- 215 · 통과 · `mapsServiceErrorsToHttp(String, int) [4/7]`
- 216 · 통과 · `mapsServiceErrorsToHttp(String, int) [5/7]`
- 217 · 통과 · `mapsServiceErrorsToHttp(String, int) [6/7]`
- 218 · 통과 · `mapsServiceErrorsToHttp(String, int) [7/7]`
- 219 · 통과 · `receivesSnakeCaseRequestAndReturnsStoredGuideWith201()`
- 220 · 통과 · `rejectsDifferentPathAndBodyIds()`
- 221 · 통과 · `rejectsDisabledPersistenceBeforeService()`
- 222 · 통과 · `rejectsInvalidPathId(String) [1/4]`
- 223 · 통과 · `rejectsInvalidPathId(String) [2/4]`
- 224 · 통과 · `rejectsInvalidPathId(String) [3/4]`
- 225 · 통과 · `rejectsInvalidPathId(String) [4/4]`
- 226 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [1/14]`
- 227 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [2/14]`
- 228 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [3/14]`
- 229 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [4/14]`
- 230 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [5/14]`
- 231 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [6/14]`
- 232 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [7/14]`
- 233 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [8/14]`
- 234 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [9/14]`
- 235 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [10/14]`
- 236 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [11/14]`
- 237 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [12/14]`
- 238 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [13/14]`
- 239 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [14/14]`
- 240 · 통과 · `rejectsMissingBody()`
- 241 · 통과 · `rejectsPostingUrlBeforeService()`
- 242 · 통과 · `requiresJsonAndPostAndJsonAccept()`

**GuideQueryControllerTests**

- 243 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [1/4]`
- 244 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [2/4]`
- 245 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [3/4]`
- 246 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [4/4]`
- 247 · 통과 · `rejectsInvalidPathTypeBeforeService(String) [1/2]`
- 248 · 통과 · `rejectsInvalidPathTypeBeforeService(String) [2/2]`
- 249 · 통과 · `returnsGuideAsJsonObjectForFrontend()`

**GuideGenerationInputTests**

- 250 · 통과 · `receivesSnakeCaseFieldsAndOnlyTwoCompanyReportTexts()`
- 251 · 통과 · `rejectsExtraCompanyMetadata()`
- 252 · 통과 · `rejectsOldCamelCaseInput()`

**GuidePersistenceMySqlTests**

- 253 · 통과 · `assignsDistinctIdsWithoutAutoIncrement()`
- 254 · 통과 · `insertsFourColumnsAndReadsBackExactGuideAndGenerationTime()`
- 255 · 통과 · `mysqlJsonColumnRejectsInvalidJson()`
- 256 · 통과 · `rechecksApplicationDeletedDuringGeneration()`
- 257 · 통과 · `rejectsDifferentApplicationId()`
- 258 · 통과 · `rejectsInvalidGenerationTime()`
- 259 · 통과 · `rejectsMissingApplicationWithoutCreatingGuide()`

**GuidePersistenceServiceTests**

- 260 · 통과 · `failsSafelyIfAllGeneratedIdsCollide()`
- 261 · 통과 · `retriesIdCollisionWithoutChangingGenerationTimeOrInput()`

**GuideQueryServiceTests**

- 262 · 통과 · `hidesDatabaseErrorDetails()`
- 263 · 통과 · `missingGuideReturnsNotFound()`
- 264 · 통과 · `parsesStoredTextAndRestoresAuthoritativeRowMetadataWithoutWriting()`
- 265 · 통과 · `rejectsInvalidIdBeforeDatabase(Long) [1/3]`
- 266 · 통과 · `rejectsInvalidIdBeforeDatabase(Long) [2/3]`
- 267 · 통과 · `rejectsInvalidIdBeforeDatabase(Long) [3/3]`
- 268 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [1/8]`
- 269 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [2/8]`
- 270 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [3/8]`
- 271 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [4/8]`
- 272 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [5/8]`
- 273 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [6/8]`
- 274 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [7/8]`
- 275 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [8/8]`

</details>

## Spring 기동 · 1건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [EnterpriseApplicationTests](../backend/src/test/java/com/ssafy/enterprise/EnterpriseApplicationTests.java) | 1 | 0 | 0 | 0 | 10.737 |

<details>
<summary>Spring 기동 개별 테스트 1건 펼치기</summary>

**EnterpriseApplicationTests**

- 276 · 통과 · `contextLoads()`

</details>
