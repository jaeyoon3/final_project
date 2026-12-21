# 통합 백엔드 테스트 결과

**227건 통과 · 실패 0 · 오류 0 · 건너뜀 0**

2026년 12월 21일 [백엔드 7a831b8](https://github.com/jaeyoon3/final_project/commit/7a831b8b9ccf82f9e8a4ad5c69d61cfca55b10ea)에서 Gradle 9.9.3의 `test compileTeamDevJava`를 실행했습니다. JDK 21.0.11과 격리 MySQL 8.0.37을 사용했습니다. Gradle이 표시한 테스트 소요 시간은 47.369초입니다. 빌드와 DB 준비 시간은 포함하지 않습니다.

[재현 절차와 별도 HTTP 점검](verification.md) · [기능별 화면](features.md) · [프로젝트 홈](../README.md)

![Gradle 테스트 227건 전체 성공과 클래스별 결과](screens/151-final-tests.jpg)

JUnit XML의 34개 클래스 집계와 Gradle HTML의 성공 항목을 대조했습니다. 아래에서 클래스명을 누르면 테스트 코드가 열립니다. 같은 메서드를 서로 다른 입력으로 실행한 경우도 각각 한 건으로 셉니다. 대괄호 안의 숫자는 해당 메서드의 실행 순번과 총 횟수입니다. 입력값과 서버 로그는 제외했습니다.

## A 기업·공시 · 71건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [CompanySearchMapperTests](../backend/src/test/java/com/ssafy/enterprise/company/CompanySearchMapperTests.java) | 3 | 0 | 0 | 0 | 0.165 |
| [CompanySearchScrollTests](../backend/src/test/java/com/ssafy/enterprise/company/CompanySearchScrollTests.java) | 4 | 0 | 0 | 0 | 0.079 |
| [DartReportXmlTests](../backend/src/test/java/com/ssafy/enterprise/company/DartReportXmlTests.java) | 3 | 0 | 0 | 0 | 0.04 |
| [DisclosureCalendarTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureCalendarTests.java) | 10 | 0 | 0 | 0 | 0.261 |
| [DisclosureChangeTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureChangeTests.java) | 4 | 0 | 0 | 0 | 0.16 |
| [DisclosureDayTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureDayTests.java) | 8 | 0 | 0 | 0 | 0.474 |
| [DisclosureHighlightTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureHighlightTests.java) | 4 | 0 | 0 | 0 | 0.088 |
| [DisclosureUpdateTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureUpdateTests.java) | 14 | 0 | 0 | 0 | 0.058 |
| [EquityExcludedMarketTests](../backend/src/test/java/com/ssafy/enterprise/company/EquityExcludedMarketTests.java) | 5 | 0 | 0 | 0 | 0.062 |
| [MarketActivityTests](../backend/src/test/java/com/ssafy/enterprise/company/MarketActivityTests.java) | 6 | 0 | 0 | 0 | 0.178 |
| [ResearchChangesTests](../backend/src/test/java/com/ssafy/enterprise/company/ResearchChangesTests.java) | 5 | 0 | 0 | 0 | 0.084 |
| [MarketDisclosureTests](../backend/src/test/java/com/ssafy/enterprise/company/MarketDisclosureTests.java) | 5 | 0 | 0 | 0 | 0.108 |

<details>
<summary>A 기업·공시 개별 테스트 71건 펼치기</summary>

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

**DisclosureUpdateTests**

- 037 · 통과 · `emptySelectedYearNeverPresentsPriorYearAsCurrent()`
- 038 · 통과 · `enoughCurrentChangesNeedNoEarlierDownloadOrCalendar()`
- 039 · 통과 · `existingMetricsDoNotRepeatAsWiderMetrics()`
- 040 · 통과 · `extraDownloadFailurePreservesLatestAndDoesNotTryOtherYears()`
- 041 · 통과 · `immediateMetricsDoNotHideAThirdToLatestTechnicalChange()`
- 042 · 통과 · `interestsNeverQuoteAFormerReportAsCurrent()`
- 043 · 통과 · `modelOmissionChecksAllParagraphsEvenLongOrReformattedOnes()`
- 044 · 통과 · `numericWiderComparisonRequiresAnEmptyImmediateComparison()`
- 045 · 통과 · `oneEarlierPairOnlyFillsMissingHighlightsAndCountsDoNotUseASlot()`
- 046 · 통과 · `oneFilingUsesPriorYearAndReturnsEarlierUpdatesEvenWhenLatestHasNoMatch()`
- 047 · 통과 · `productListRequiresRetainedSeriesAndOrder()`
- 048 · 통과 · `sentenceInsertionAndOmissionKeepQuotesOnTheCorrectSide()`
- 049 · 통과 · `twoCurrentHighlightsLeaveOneEarlierSlotAndNoWiderComparison()`
- 050 · 통과 · `unchangedTechnicalParagraphRemainsACurrentInterestWithoutAChangeClaim()`

**EquityExcludedMarketTests**

- 051 · 통과 · `classificationFailureNeverFallsBackToUnfilteredValuesOrBlocksTheOriginalView()`
- 052 · 통과 · `filteredAndOriginalWindowsUseIndependentCaches()`
- 053 · 통과 · `onlyEquityCanProduceAnEmptyResultAndNoDataSkipsBothCategoryRequests()`
- 054 · 통과 · `rejectsMismatchedReceiptsAndAChangingCurrentDay()`
- 055 · 통과 · `unionOfBothCategoriesIsRemovedOnceAndPreviewContinuesToNextMarketPage()`

**MarketActivityTests**

- 056 · 통과 · `aStalledProviderIsInterruptedAndRateLimited()`
- 057 · 통과 · `inclusiveSeoulBoundsAndKeyAreCheckedBeforeFetching()`
- 058 · 통과 · `readsOneMarketPageAndOnlyPaginatesTheTwoExcludedFeeds()`
- 059 · 통과 · `rejectsChangedTodayAndDoesNotTurnFailedRangesIntoZeros()`
- 060 · 통과 · `reusesOverlappingDatesAndRefreshesTodayAtTenMinutesAndMidnight()`
- 061 · 통과 · `threeWorkersShareOverlappingRequestsAcrossUsers()`

**ResearchChangesTests**

- 062 · 통과 · `addedAndRemovedBulletsQuoteOnlyTheCorrespondingResearchRow()`
- 063 · 통과 · `extraResearchEvidenceDoesNotExpandTheDefaultDatabasePassages()`
- 064 · 통과 · `formattingAloneOrAnUnrelatedHeadingDoesNotEstablishAChange()`
- 065 · 통과 · `pairsNumberedResearchDescriptionsAcrossSeparateAndInlineParagraphs()`
- 066 · 통과 · `reorderingAndPunctuationAreIgnoredAndOneSharedBulletIsInsufficient()`

**MarketDisclosureTests**

- 067 · 통과 · `cachesDaysSeparatelyAndRefreshesThePreviouslyPartialDayAtMidnight()`
- 068 · 통과 · `concurrentReadersShareFourWorkersAndOneWindow()`
- 069 · 통과 · `missingKeyUpstreamFailureAndCooldownNeverReturnInventedZeros()`
- 070 · 통과 · `singleDateNoCorpFilterUsesTotalAndOnlyFirstTenFilings()`
- 071 · 통과 · `timeoutFailsTheWholeWindow()`

</details>

## B 인증·문서 · 12건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [GoogleAuthApiTest](../backend/src/test/java/com/ssafy/enterprise/auth/GoogleAuthApiTest.java) | 2 | 0 | 0 | 0 | 6.433 |
| [GoogleIdentityVerifierTest](../backend/src/test/java/com/ssafy/enterprise/auth/GoogleIdentityVerifierTest.java) | 3 | 0 | 0 | 0 | 0.444 |
| [PasswordResetApiTest](../backend/src/test/java/com/ssafy/enterprise/auth/PasswordResetApiTest.java) | 5 | 0 | 0 | 0 | 3.868 |
| [DocumentApiTest](../backend/src/test/java/com/ssafy/enterprise/document/DocumentApiTest.java) | 2 | 0 | 0 | 0 | 2.223 |

<details>
<summary>B 인증·문서 개별 테스트 12건 펼치기</summary>

**GoogleAuthApiTest**

- 072 · 통과 · `requiresHeaderAndBrowserCookie()`
- 073 · 통과 · `sameEmailDoesNotLinkWithoutPasswordAndBearerAndGoogleCannotChangeOwner()`

**GoogleIdentityVerifierTest**

- 074 · 통과 · `checksSignatureIssuerAudienceAuthorizedPartyTimeSubjectEmailAndNonce()`
- 075 · 통과 · `expiresReplacesAndConsumesChallenges()`
- 076 · 통과 · `noClientIdDisablesTheExchange()`

**PasswordResetApiTest**

- 077 · 통과 · `changesPasswordOnceAndRevokesEverySessionForOnlyThisMember()`
- 078 · 통과 · `concurrentSubmissionsCanOnlyChangePasswordOnce()`
- 079 · 통과 · `invalidPasswordDoesNotConsumeTheLink()`
- 080 · 통과 · `limitsMailPerAccount()`
- 081 · 통과 · `rejectsInvalidExpiredAndDeactivatedLinksWithoutChangingPassword()`

**DocumentApiTest**

- 082 · 통과 · `savesRealUploadForAuthenticatedOwnerAndHidesItFromOtherAccount()`
- 083 · 통과 · `updatesProfileRevokesOneTokenAndBlocksAllAccessAfterDeactivation()`

</details>

## C 지원 건 · 4건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [ApplicationApiTest](../backend/src/test/java/com/ssafy/enterprise/application/ApplicationApiTest.java) | 2 | 0 | 0 | 0 | 3.432 |
| [ApplicationGuideControllerTest](../backend/src/test/java/com/ssafy/enterprise/application/ApplicationGuideControllerTest.java) | 2 | 0 | 0 | 0 | 0.882 |

<details>
<summary>C 지원 건 개별 테스트 4건 펼치기</summary>

**ApplicationApiTest**

- 084 · 통과 · `comparesStoredDocumentIdsByValueAndOnlyForTheirOwner()`
- 085 · 통과 · `ownerCanCreateReviseReadAndDeleteWithVersionHistory()`

**ApplicationGuideControllerTest**

- 086 · 통과 · `doesNotPublishWhenInputChangedDuringGeneration()`
- 087 · 통과 · `generatesWithServerInputAndChecksSnapshotBeforeSaving()`

</details>

## D 가이드 · 139건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [GmsConnectionServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GmsConnectionServiceTests.java) | 2 | 0 | 0 | 0 | 3.093 |
| [GuideAiResultParserTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideAiResultParserTests.java) | 17 | 0 | 0 | 0 | 0.143 |
| [GuideCreationServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideCreationServiceTests.java) | 6 | 0 | 0 | 0 | 0.024 |
| [GuideDemoConfigurationTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideDemoConfigurationTests.java) | 2 | 0 | 0 | 0 | 0.143 |
| [GuideGenerationServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideGenerationServiceTests.java) | 13 | 0 | 0 | 0 | 1.405 |
| [GuideResultValidatorTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideResultValidatorTests.java) | 19 | 0 | 0 | 0 | 0.052 |
| [LinkedGuideDocumentTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/LinkedGuideDocumentTests.java) | 4 | 0 | 0 | 0 | 1.278 |
| [LocalPdfLoaderTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/LocalPdfLoaderTests.java) | 5 | 0 | 0 | 0 | 0.084 |
| [GuideApiIntegrationTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideApiIntegrationTests.java) | 5 | 0 | 0 | 0 | 3.874 |
| [GuideControllerTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideControllerTests.java) | 33 | 0 | 0 | 0 | 1.37 |
| [GuideQueryControllerTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideQueryControllerTests.java) | 7 | 0 | 0 | 0 | 0.727 |
| [GuideGenerationInputTests](../backend/src/test/java/com/ssafy/enterprise/guide/dto/GuideGenerationInputTests.java) | 3 | 0 | 0 | 0 | 0.016 |
| [GuidePersistenceMySqlTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuidePersistenceMySqlTests.java) | 7 | 0 | 0 | 0 | 0.991 |
| [GuidePersistenceServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuidePersistenceServiceTests.java) | 2 | 0 | 0 | 0 | 0.173 |
| [GuideQueryServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuideQueryServiceTests.java) | 14 | 0 | 0 | 0 | 0.026 |

<details>
<summary>D 가이드 개별 테스트 139건 펼치기</summary>

**GmsConnectionServiceTests**

- 088 · 통과 · `doesNotAutomaticallyRetryFailedConnectionCheck()`
- 089 · 통과 · `sendsResponsesRequestThroughSpringAiAndReadsText()`

**GuideAiResultParserTests**

- 090 · 통과 · `parsesCompleteTypedGuide()`
- 091 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [1/16]`
- 092 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [2/16]`
- 093 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [3/16]`
- 094 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [4/16]`
- 095 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [5/16]`
- 096 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [6/16]`
- 097 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [7/16]`
- 098 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [8/16]`
- 099 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [9/16]`
- 100 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [10/16]`
- 101 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [11/16]`
- 102 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [12/16]`
- 103 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [13/16]`
- 104 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [14/16]`
- 105 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [15/16]`
- 106 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [16/16]`

**GuideCreationServiceTests**

- 107 · 통과 · `checksApplicationThenGeneratesAndSaves()`
- 108 · 통과 · `doesNotGenerateIfApplicationDoesNotExist()`
- 109 · 통과 · `doesNotSaveIfGenerationFailsValidation()`
- 110 · 통과 · `failsBeforeAiWhenDatabaseModeIsNotConfigured()`
- 111 · 통과 · `hidesTransactionFailureDetails()`
- 112 · 통과 · `keepsFileOnlyModeWithoutDatabase()`

**GuideDemoConfigurationTests**

- 113 · 통과 · `httpProfileKeepsWebServerRunningAndEnablesPersistenceWithoutCliRunner()`
- 114 · 통과 · `pdfDemoKeepsItsOwnTimeoutWhenGmsProfileIsIncluded()`

**GuideGenerationServiceTests**

- 115 · 통과 · `doesNotCreateOrOverwriteResultFileWhenGenerationIsInvalid(boolean) [1/2]`
- 116 · 통과 · `doesNotCreateOrOverwriteResultFileWhenGenerationIsInvalid(boolean) [2/2]`
- 117 · 통과 · `refusesPdfOutsideStorageBeforeCallingAi()`
- 118 · 통과 · `rejectsCitationToAnUnavailableChangeSummary()`
- 119 · 통과 · `rejectsIncompleteResponseEvenIfItsJsonLooksValid()`
- 120 · 통과 · `rejectsInventedCitationReference()`
- 121 · 통과 · `rejectsNonexistentPageReturnedByAi()`
- 122 · 통과 · `rejectsSelectedPageBeforeCallingAi()`
- 123 · 통과 · `reportsProviderFailureWithoutRetryOrLeakingItsBody()`
- 124 · 통과 · `sendsPdfBytesAndRequestedContextWithStructuredOutputThroughSpringAi()`
- 125 · 통과 · `treatsMissingOrEmptyReportTextsAsNoCompanyData()`
- 126 · 통과 · `usesChangeSummaryWhenSummaryIsBlank()`
- 127 · 통과 · `usesSummaryWhenChangeSummaryIsMissing()`

**GuideResultValidatorTests**

- 128 · 통과 · `acceptsLastActualPage()`
- 129 · 통과 · `rejectsBrokenPageOrReference(String, String) [1/17]`
- 130 · 통과 · `rejectsBrokenPageOrReference(String, String) [2/17]`
- 131 · 통과 · `rejectsBrokenPageOrReference(String, String) [3/17]`
- 132 · 통과 · `rejectsBrokenPageOrReference(String, String) [4/17]`
- 133 · 통과 · `rejectsBrokenPageOrReference(String, String) [5/17]`
- 134 · 통과 · `rejectsBrokenPageOrReference(String, String) [6/17]`
- 135 · 통과 · `rejectsBrokenPageOrReference(String, String) [7/17]`
- 136 · 통과 · `rejectsBrokenPageOrReference(String, String) [8/17]`
- 137 · 통과 · `rejectsBrokenPageOrReference(String, String) [9/17]`
- 138 · 통과 · `rejectsBrokenPageOrReference(String, String) [10/17]`
- 139 · 통과 · `rejectsBrokenPageOrReference(String, String) [11/17]`
- 140 · 통과 · `rejectsBrokenPageOrReference(String, String) [12/17]`
- 141 · 통과 · `rejectsBrokenPageOrReference(String, String) [13/17]`
- 142 · 통과 · `rejectsBrokenPageOrReference(String, String) [14/17]`
- 143 · 통과 · `rejectsBrokenPageOrReference(String, String) [15/17]`
- 144 · 통과 · `rejectsBrokenPageOrReference(String, String) [16/17]`
- 145 · 통과 · `rejectsBrokenPageOrReference(String, String) [17/17]`
- 146 · 통과 · `rejectsCitationOutsideSelectedPageEvenIfItExistsInPdf()`

**LinkedGuideDocumentTests**

- 147 · 통과 · `ignoresStaleClientFilenameAndPath()`
- 148 · 통과 · `readsStoredBytesAndOriginalDisplayNameUsingOnlyIds()`
- 149 · 통과 · `requiresBothApplicationLinkAndSameOwner()`
- 150 · 통과 · `storedFileMustBeInsideUploadDirectory()`

**LocalPdfLoaderTests**

- 151 · 통과 · `countsPagesAndPreservesOriginalPdfBytes()`
- 152 · 통과 · `rejectsBrokenPdfEvenIfItStartsWithPdfHeader()`
- 153 · 통과 · `rejectsPasswordProtectedPdf()`
- 154 · 통과 · `rejectsPdfWithoutPages()`
- 155 · 통과 · `rejectsSelectedPageBeyondActualPageCount()`

**GuideApiIntegrationTests**

- 156 · 통과 · `http201MeansActualGuideWasSavedWithApplicationAndCompletionTime()`
- 157 · 통과 · `invalidAiResultReturns502AndCreatesNoDatabaseRow()`
- 158 · 통과 · `invalidGuideIdReturns400WithoutCallingAi()`
- 159 · 통과 · `missingGuideReturns404WithoutCallingAi()`
- 160 · 통과 · `pathMismatchReturns400WithoutAiOrDatabaseInsert()`

**GuideControllerTests**

- 161 · 통과 · `doesNotReturnCreatedForAnUnsavedGuide()`
- 162 · 통과 · `hidesUnexpectedExceptionDetails()`
- 163 · 통과 · `mapsServiceErrorsToHttp(String, int) [1/7]`
- 164 · 통과 · `mapsServiceErrorsToHttp(String, int) [2/7]`
- 165 · 통과 · `mapsServiceErrorsToHttp(String, int) [3/7]`
- 166 · 통과 · `mapsServiceErrorsToHttp(String, int) [4/7]`
- 167 · 통과 · `mapsServiceErrorsToHttp(String, int) [5/7]`
- 168 · 통과 · `mapsServiceErrorsToHttp(String, int) [6/7]`
- 169 · 통과 · `mapsServiceErrorsToHttp(String, int) [7/7]`
- 170 · 통과 · `receivesSnakeCaseRequestAndReturnsStoredGuideWith201()`
- 171 · 통과 · `rejectsDifferentPathAndBodyIds()`
- 172 · 통과 · `rejectsDisabledPersistenceBeforeService()`
- 173 · 통과 · `rejectsInvalidPathId(String) [1/4]`
- 174 · 통과 · `rejectsInvalidPathId(String) [2/4]`
- 175 · 통과 · `rejectsInvalidPathId(String) [3/4]`
- 176 · 통과 · `rejectsInvalidPathId(String) [4/4]`
- 177 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [1/14]`
- 178 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [2/14]`
- 179 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [3/14]`
- 180 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [4/14]`
- 181 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [5/14]`
- 182 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [6/14]`
- 183 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [7/14]`
- 184 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [8/14]`
- 185 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [9/14]`
- 186 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [10/14]`
- 187 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [11/14]`
- 188 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [12/14]`
- 189 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [13/14]`
- 190 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [14/14]`
- 191 · 통과 · `rejectsMissingBody()`
- 192 · 통과 · `rejectsPostingUrlBeforeService()`
- 193 · 통과 · `requiresJsonAndPostAndJsonAccept()`

**GuideQueryControllerTests**

- 194 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [1/4]`
- 195 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [2/4]`
- 196 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [3/4]`
- 197 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [4/4]`
- 198 · 통과 · `rejectsInvalidPathTypeBeforeService(String) [1/2]`
- 199 · 통과 · `rejectsInvalidPathTypeBeforeService(String) [2/2]`
- 200 · 통과 · `returnsGuideAsJsonObjectForFrontend()`

**GuideGenerationInputTests**

- 201 · 통과 · `receivesSnakeCaseFieldsAndOnlyTwoCompanyReportTexts()`
- 202 · 통과 · `rejectsExtraCompanyMetadata()`
- 203 · 통과 · `rejectsOldCamelCaseInput()`

**GuidePersistenceMySqlTests**

- 204 · 통과 · `assignsDistinctIdsWithoutAutoIncrement()`
- 205 · 통과 · `insertsFourColumnsAndReadsBackExactGuideAndGenerationTime()`
- 206 · 통과 · `mysqlJsonColumnRejectsInvalidJson()`
- 207 · 통과 · `rechecksApplicationDeletedDuringGeneration()`
- 208 · 통과 · `rejectsDifferentApplicationId()`
- 209 · 통과 · `rejectsInvalidGenerationTime()`
- 210 · 통과 · `rejectsMissingApplicationWithoutCreatingGuide()`

**GuidePersistenceServiceTests**

- 211 · 통과 · `failsSafelyIfAllGeneratedIdsCollide()`
- 212 · 통과 · `retriesIdCollisionWithoutChangingGenerationTimeOrInput()`

**GuideQueryServiceTests**

- 213 · 통과 · `hidesDatabaseErrorDetails()`
- 214 · 통과 · `missingGuideReturnsNotFound()`
- 215 · 통과 · `parsesStoredTextAndRestoresAuthoritativeRowMetadataWithoutWriting()`
- 216 · 통과 · `rejectsInvalidIdBeforeDatabase(Long) [1/3]`
- 217 · 통과 · `rejectsInvalidIdBeforeDatabase(Long) [2/3]`
- 218 · 통과 · `rejectsInvalidIdBeforeDatabase(Long) [3/3]`
- 219 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [1/8]`
- 220 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [2/8]`
- 221 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [3/8]`
- 222 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [4/8]`
- 223 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [5/8]`
- 224 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [6/8]`
- 225 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [7/8]`
- 226 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [8/8]`

</details>

## Spring 기동 · 1건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [EnterpriseApplicationTests](../backend/src/test/java/com/ssafy/enterprise/EnterpriseApplicationTests.java) | 1 | 0 | 0 | 0 | 11.391 |

<details>
<summary>Spring 기동 개별 테스트 1건 펼치기</summary>

**EnterpriseApplicationTests**

- 227 · 통과 · `contextLoads()`

</details>
