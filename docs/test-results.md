# 통합 백엔드 테스트 결과

**216건 통과 · 실패 0 · 오류 0 · 건너뜀 0**

2026년 12월 21일 [백엔드 984d594](https://github.com/jaeyoon3/final_project/commit/984d5948b93da83d336b2a54b00af6a1b81894d1)에서 Gradle 9.9.3의 `test compileTeamDevJava`를 실행했습니다. JDK 21.0.11과 격리 MySQL 8.0.37을 사용했습니다. Gradle이 표시한 테스트 소요 시간은 45.096초입니다. 빌드와 DB 준비 시간은 포함하지 않습니다.

[재현 절차와 별도 HTTP 점검](verification.md) · [기능별 화면](features.md) · [프로젝트 홈](../README.md)

![Gradle 테스트 216건 전체 성공과 클래스별 결과](screens/145-gradle.jpg)

JUnit XML의 33개 클래스 집계와 Gradle HTML의 성공 항목을 대조했습니다. 아래에서 클래스명을 누르면 테스트 코드가 열립니다. 같은 메서드를 서로 다른 입력으로 실행한 경우도 각각 한 건으로 셉니다. 대괄호 안의 숫자는 해당 메서드의 실행 순번과 총 횟수입니다. 입력값과 서버 로그는 제외했습니다.

## A 기업·공시 · 60건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [CompanySearchMapperTests](../backend/src/test/java/com/ssafy/enterprise/company/CompanySearchMapperTests.java) | 3 | 0 | 0 | 0 | 0.157 |
| [CompanySearchScrollTests](../backend/src/test/java/com/ssafy/enterprise/company/CompanySearchScrollTests.java) | 4 | 0 | 0 | 0 | 0.078 |
| [DartReportXmlTests](../backend/src/test/java/com/ssafy/enterprise/company/DartReportXmlTests.java) | 3 | 0 | 0 | 0 | 0.048 |
| [DisclosureCalendarTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureCalendarTests.java) | 10 | 0 | 0 | 0 | 0.251 |
| [DisclosureChangeTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureChangeTests.java) | 4 | 0 | 0 | 0 | 0.144 |
| [DisclosureDayTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureDayTests.java) | 8 | 0 | 0 | 0 | 0.368 |
| [DisclosureHighlightTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureHighlightTests.java) | 4 | 0 | 0 | 0 | 0.082 |
| [DisclosureUpdateTests](../backend/src/test/java/com/ssafy/enterprise/company/DisclosureUpdateTests.java) | 8 | 0 | 0 | 0 | 0.035 |
| [EquityExcludedMarketTests](../backend/src/test/java/com/ssafy/enterprise/company/EquityExcludedMarketTests.java) | 5 | 0 | 0 | 0 | 0.06 |
| [MarketActivityTests](../backend/src/test/java/com/ssafy/enterprise/company/MarketActivityTests.java) | 6 | 0 | 0 | 0 | 0.176 |
| [MarketDisclosureTests](../backend/src/test/java/com/ssafy/enterprise/company/MarketDisclosureTests.java) | 5 | 0 | 0 | 0 | 0.111 |

<details>
<summary>A 기업·공시 개별 테스트 60건 펼치기</summary>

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
- 039 · 통과 · `extraDownloadFailurePreservesLatestAndDoesNotTryOtherYears()`
- 040 · 통과 · `modelOmissionChecksAllParagraphsEvenLongOrReformattedOnes()`
- 041 · 통과 · `oneEarlierPairOnlyFillsMissingHighlightsAndCountsDoNotUseASlot()`
- 042 · 통과 · `oneFilingUsesPriorYearAndReturnsEarlierUpdatesEvenWhenLatestHasNoMatch()`
- 043 · 통과 · `productListRequiresRetainedSeriesAndOrder()`
- 044 · 통과 · `sentenceInsertionAndOmissionKeepQuotesOnTheCorrectSide()`

**EquityExcludedMarketTests**

- 045 · 통과 · `classificationFailureNeverFallsBackToUnfilteredValuesOrBlocksTheOriginalView()`
- 046 · 통과 · `filteredAndOriginalWindowsUseIndependentCaches()`
- 047 · 통과 · `onlyEquityCanProduceAnEmptyResultAndNoDataSkipsBothCategoryRequests()`
- 048 · 통과 · `rejectsMismatchedReceiptsAndAChangingCurrentDay()`
- 049 · 통과 · `unionOfBothCategoriesIsRemovedOnceAndPreviewContinuesToNextMarketPage()`

**MarketActivityTests**

- 050 · 통과 · `aStalledProviderIsInterruptedAndRateLimited()`
- 051 · 통과 · `inclusiveSeoulBoundsAndKeyAreCheckedBeforeFetching()`
- 052 · 통과 · `readsOneMarketPageAndOnlyPaginatesTheTwoExcludedFeeds()`
- 053 · 통과 · `rejectsChangedTodayAndDoesNotTurnFailedRangesIntoZeros()`
- 054 · 통과 · `reusesOverlappingDatesAndRefreshesTodayAtTenMinutesAndMidnight()`
- 055 · 통과 · `threeWorkersShareOverlappingRequestsAcrossUsers()`

**MarketDisclosureTests**

- 056 · 통과 · `cachesDaysSeparatelyAndRefreshesThePreviouslyPartialDayAtMidnight()`
- 057 · 통과 · `concurrentReadersShareFourWorkersAndOneWindow()`
- 058 · 통과 · `missingKeyUpstreamFailureAndCooldownNeverReturnInventedZeros()`
- 059 · 통과 · `singleDateNoCorpFilterUsesTotalAndOnlyFirstTenFilings()`
- 060 · 통과 · `timeoutFailsTheWholeWindow()`

</details>

## B 인증·문서 · 12건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [GoogleAuthApiTest](../backend/src/test/java/com/ssafy/enterprise/auth/GoogleAuthApiTest.java) | 2 | 0 | 0 | 0 | 5.77 |
| [GoogleIdentityVerifierTest](../backend/src/test/java/com/ssafy/enterprise/auth/GoogleIdentityVerifierTest.java) | 3 | 0 | 0 | 0 | 0.538 |
| [PasswordResetApiTest](../backend/src/test/java/com/ssafy/enterprise/auth/PasswordResetApiTest.java) | 5 | 0 | 0 | 0 | 3.949 |
| [DocumentApiTest](../backend/src/test/java/com/ssafy/enterprise/document/DocumentApiTest.java) | 2 | 0 | 0 | 0 | 2.453 |

<details>
<summary>B 인증·문서 개별 테스트 12건 펼치기</summary>

**GoogleAuthApiTest**

- 061 · 통과 · `requiresHeaderAndBrowserCookie()`
- 062 · 통과 · `sameEmailDoesNotLinkWithoutPasswordAndBearerAndGoogleCannotChangeOwner()`

**GoogleIdentityVerifierTest**

- 063 · 통과 · `checksSignatureIssuerAudienceAuthorizedPartyTimeSubjectEmailAndNonce()`
- 064 · 통과 · `expiresReplacesAndConsumesChallenges()`
- 065 · 통과 · `noClientIdDisablesTheExchange()`

**PasswordResetApiTest**

- 066 · 통과 · `changesPasswordOnceAndRevokesEverySessionForOnlyThisMember()`
- 067 · 통과 · `concurrentSubmissionsCanOnlyChangePasswordOnce()`
- 068 · 통과 · `invalidPasswordDoesNotConsumeTheLink()`
- 069 · 통과 · `limitsMailPerAccount()`
- 070 · 통과 · `rejectsInvalidExpiredAndDeactivatedLinksWithoutChangingPassword()`

**DocumentApiTest**

- 071 · 통과 · `savesRealUploadForAuthenticatedOwnerAndHidesItFromOtherAccount()`
- 072 · 통과 · `updatesProfileRevokesOneTokenAndBlocksAllAccessAfterDeactivation()`

</details>

## C 지원 건 · 4건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [ApplicationApiTest](../backend/src/test/java/com/ssafy/enterprise/application/ApplicationApiTest.java) | 2 | 0 | 0 | 0 | 3.464 |
| [ApplicationGuideControllerTest](../backend/src/test/java/com/ssafy/enterprise/application/ApplicationGuideControllerTest.java) | 2 | 0 | 0 | 0 | 0.903 |

<details>
<summary>C 지원 건 개별 테스트 4건 펼치기</summary>

**ApplicationApiTest**

- 073 · 통과 · `comparesStoredDocumentIdsByValueAndOnlyForTheirOwner()`
- 074 · 통과 · `ownerCanCreateReviseReadAndDeleteWithVersionHistory()`

**ApplicationGuideControllerTest**

- 075 · 통과 · `doesNotPublishWhenInputChangedDuringGeneration()`
- 076 · 통과 · `generatesWithServerInputAndChecksSnapshotBeforeSaving()`

</details>

## D 가이드 · 139건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [GmsConnectionServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GmsConnectionServiceTests.java) | 2 | 0 | 0 | 0 | 2.987 |
| [GuideAiResultParserTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideAiResultParserTests.java) | 17 | 0 | 0 | 0 | 0.124 |
| [GuideCreationServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideCreationServiceTests.java) | 6 | 0 | 0 | 0 | 0.016 |
| [GuideDemoConfigurationTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideDemoConfigurationTests.java) | 2 | 0 | 0 | 0 | 0.108 |
| [GuideGenerationServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideGenerationServiceTests.java) | 13 | 0 | 0 | 0 | 1.199 |
| [GuideResultValidatorTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/GuideResultValidatorTests.java) | 19 | 0 | 0 | 0 | 0.049 |
| [LinkedGuideDocumentTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/LinkedGuideDocumentTests.java) | 4 | 0 | 0 | 0 | 1.075 |
| [LocalPdfLoaderTests](../backend/src/test/java/com/ssafy/enterprise/guide/ai/LocalPdfLoaderTests.java) | 5 | 0 | 0 | 0 | 0.097 |
| [GuideApiIntegrationTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideApiIntegrationTests.java) | 5 | 0 | 0 | 0 | 4.199 |
| [GuideControllerTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideControllerTests.java) | 33 | 0 | 0 | 0 | 1.294 |
| [GuideQueryControllerTests](../backend/src/test/java/com/ssafy/enterprise/guide/api/GuideQueryControllerTests.java) | 7 | 0 | 0 | 0 | 0.756 |
| [GuideGenerationInputTests](../backend/src/test/java/com/ssafy/enterprise/guide/dto/GuideGenerationInputTests.java) | 3 | 0 | 0 | 0 | 0.018 |
| [GuidePersistenceMySqlTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuidePersistenceMySqlTests.java) | 7 | 0 | 0 | 0 | 0.997 |
| [GuidePersistenceServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuidePersistenceServiceTests.java) | 2 | 0 | 0 | 0 | 0.171 |
| [GuideQueryServiceTests](../backend/src/test/java/com/ssafy/enterprise/guide/persistence/GuideQueryServiceTests.java) | 14 | 0 | 0 | 0 | 0.028 |

<details>
<summary>D 가이드 개별 테스트 139건 펼치기</summary>

**GmsConnectionServiceTests**

- 077 · 통과 · `doesNotAutomaticallyRetryFailedConnectionCheck()`
- 078 · 통과 · `sendsResponsesRequestThroughSpringAiAndReadsText()`

**GuideAiResultParserTests**

- 079 · 통과 · `parsesCompleteTypedGuide()`
- 080 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [1/16]`
- 081 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [2/16]`
- 082 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [3/16]`
- 083 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [4/16]`
- 084 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [5/16]`
- 085 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [6/16]`
- 086 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [7/16]`
- 087 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [8/16]`
- 088 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [9/16]`
- 089 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [10/16]`
- 090 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [11/16]`
- 091 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [12/16]`
- 092 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [13/16]`
- 093 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [14/16]`
- 094 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [15/16]`
- 095 · 통과 · `rejectsInvalidOutputWithoutExposingItsContents(String, String) [16/16]`

**GuideCreationServiceTests**

- 096 · 통과 · `checksApplicationThenGeneratesAndSaves()`
- 097 · 통과 · `doesNotGenerateIfApplicationDoesNotExist()`
- 098 · 통과 · `doesNotSaveIfGenerationFailsValidation()`
- 099 · 통과 · `failsBeforeAiWhenDatabaseModeIsNotConfigured()`
- 100 · 통과 · `hidesTransactionFailureDetails()`
- 101 · 통과 · `keepsFileOnlyModeWithoutDatabase()`

**GuideDemoConfigurationTests**

- 102 · 통과 · `httpProfileKeepsWebServerRunningAndEnablesPersistenceWithoutCliRunner()`
- 103 · 통과 · `pdfDemoKeepsItsOwnTimeoutWhenGmsProfileIsIncluded()`

**GuideGenerationServiceTests**

- 104 · 통과 · `doesNotCreateOrOverwriteResultFileWhenGenerationIsInvalid(boolean) [1/2]`
- 105 · 통과 · `doesNotCreateOrOverwriteResultFileWhenGenerationIsInvalid(boolean) [2/2]`
- 106 · 통과 · `refusesPdfOutsideStorageBeforeCallingAi()`
- 107 · 통과 · `rejectsCitationToAnUnavailableChangeSummary()`
- 108 · 통과 · `rejectsIncompleteResponseEvenIfItsJsonLooksValid()`
- 109 · 통과 · `rejectsInventedCitationReference()`
- 110 · 통과 · `rejectsNonexistentPageReturnedByAi()`
- 111 · 통과 · `rejectsSelectedPageBeforeCallingAi()`
- 112 · 통과 · `reportsProviderFailureWithoutRetryOrLeakingItsBody()`
- 113 · 통과 · `sendsPdfBytesAndRequestedContextWithStructuredOutputThroughSpringAi()`
- 114 · 통과 · `treatsMissingOrEmptyReportTextsAsNoCompanyData()`
- 115 · 통과 · `usesChangeSummaryWhenSummaryIsBlank()`
- 116 · 통과 · `usesSummaryWhenChangeSummaryIsMissing()`

**GuideResultValidatorTests**

- 117 · 통과 · `acceptsLastActualPage()`
- 118 · 통과 · `rejectsBrokenPageOrReference(String, String) [1/17]`
- 119 · 통과 · `rejectsBrokenPageOrReference(String, String) [2/17]`
- 120 · 통과 · `rejectsBrokenPageOrReference(String, String) [3/17]`
- 121 · 통과 · `rejectsBrokenPageOrReference(String, String) [4/17]`
- 122 · 통과 · `rejectsBrokenPageOrReference(String, String) [5/17]`
- 123 · 통과 · `rejectsBrokenPageOrReference(String, String) [6/17]`
- 124 · 통과 · `rejectsBrokenPageOrReference(String, String) [7/17]`
- 125 · 통과 · `rejectsBrokenPageOrReference(String, String) [8/17]`
- 126 · 통과 · `rejectsBrokenPageOrReference(String, String) [9/17]`
- 127 · 통과 · `rejectsBrokenPageOrReference(String, String) [10/17]`
- 128 · 통과 · `rejectsBrokenPageOrReference(String, String) [11/17]`
- 129 · 통과 · `rejectsBrokenPageOrReference(String, String) [12/17]`
- 130 · 통과 · `rejectsBrokenPageOrReference(String, String) [13/17]`
- 131 · 통과 · `rejectsBrokenPageOrReference(String, String) [14/17]`
- 132 · 통과 · `rejectsBrokenPageOrReference(String, String) [15/17]`
- 133 · 통과 · `rejectsBrokenPageOrReference(String, String) [16/17]`
- 134 · 통과 · `rejectsBrokenPageOrReference(String, String) [17/17]`
- 135 · 통과 · `rejectsCitationOutsideSelectedPageEvenIfItExistsInPdf()`

**LinkedGuideDocumentTests**

- 136 · 통과 · `ignoresStaleClientFilenameAndPath()`
- 137 · 통과 · `readsStoredBytesAndOriginalDisplayNameUsingOnlyIds()`
- 138 · 통과 · `requiresBothApplicationLinkAndSameOwner()`
- 139 · 통과 · `storedFileMustBeInsideUploadDirectory()`

**LocalPdfLoaderTests**

- 140 · 통과 · `countsPagesAndPreservesOriginalPdfBytes()`
- 141 · 통과 · `rejectsBrokenPdfEvenIfItStartsWithPdfHeader()`
- 142 · 통과 · `rejectsPasswordProtectedPdf()`
- 143 · 통과 · `rejectsPdfWithoutPages()`
- 144 · 통과 · `rejectsSelectedPageBeyondActualPageCount()`

**GuideApiIntegrationTests**

- 145 · 통과 · `http201MeansActualGuideWasSavedWithApplicationAndCompletionTime()`
- 146 · 통과 · `invalidAiResultReturns502AndCreatesNoDatabaseRow()`
- 147 · 통과 · `invalidGuideIdReturns400WithoutCallingAi()`
- 148 · 통과 · `missingGuideReturns404WithoutCallingAi()`
- 149 · 통과 · `pathMismatchReturns400WithoutAiOrDatabaseInsert()`

**GuideControllerTests**

- 150 · 통과 · `doesNotReturnCreatedForAnUnsavedGuide()`
- 151 · 통과 · `hidesUnexpectedExceptionDetails()`
- 152 · 통과 · `mapsServiceErrorsToHttp(String, int) [1/7]`
- 153 · 통과 · `mapsServiceErrorsToHttp(String, int) [2/7]`
- 154 · 통과 · `mapsServiceErrorsToHttp(String, int) [3/7]`
- 155 · 통과 · `mapsServiceErrorsToHttp(String, int) [4/7]`
- 156 · 통과 · `mapsServiceErrorsToHttp(String, int) [5/7]`
- 157 · 통과 · `mapsServiceErrorsToHttp(String, int) [6/7]`
- 158 · 통과 · `mapsServiceErrorsToHttp(String, int) [7/7]`
- 159 · 통과 · `receivesSnakeCaseRequestAndReturnsStoredGuideWith201()`
- 160 · 통과 · `rejectsDifferentPathAndBodyIds()`
- 161 · 통과 · `rejectsDisabledPersistenceBeforeService()`
- 162 · 통과 · `rejectsInvalidPathId(String) [1/4]`
- 163 · 통과 · `rejectsInvalidPathId(String) [2/4]`
- 164 · 통과 · `rejectsInvalidPathId(String) [3/4]`
- 165 · 통과 · `rejectsInvalidPathId(String) [4/4]`
- 166 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [1/14]`
- 167 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [2/14]`
- 168 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [3/14]`
- 169 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [4/14]`
- 170 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [5/14]`
- 171 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [6/14]`
- 172 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [7/14]`
- 173 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [8/14]`
- 174 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [9/14]`
- 175 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [10/14]`
- 176 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [11/14]`
- 177 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [12/14]`
- 178 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [13/14]`
- 179 · 통과 · `rejectsInvalidRequestBeforeService(String, String) [14/14]`
- 180 · 통과 · `rejectsMissingBody()`
- 181 · 통과 · `rejectsPostingUrlBeforeService()`
- 182 · 통과 · `requiresJsonAndPostAndJsonAccept()`

**GuideQueryControllerTests**

- 183 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [1/4]`
- 184 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [2/4]`
- 185 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [3/4]`
- 186 · 통과 · `mapsQueryFailuresToHttpStatus(String, int) [4/4]`
- 187 · 통과 · `rejectsInvalidPathTypeBeforeService(String) [1/2]`
- 188 · 통과 · `rejectsInvalidPathTypeBeforeService(String) [2/2]`
- 189 · 통과 · `returnsGuideAsJsonObjectForFrontend()`

**GuideGenerationInputTests**

- 190 · 통과 · `receivesSnakeCaseFieldsAndOnlyTwoCompanyReportTexts()`
- 191 · 통과 · `rejectsExtraCompanyMetadata()`
- 192 · 통과 · `rejectsOldCamelCaseInput()`

**GuidePersistenceMySqlTests**

- 193 · 통과 · `assignsDistinctIdsWithoutAutoIncrement()`
- 194 · 통과 · `insertsFourColumnsAndReadsBackExactGuideAndGenerationTime()`
- 195 · 통과 · `mysqlJsonColumnRejectsInvalidJson()`
- 196 · 통과 · `rechecksApplicationDeletedDuringGeneration()`
- 197 · 통과 · `rejectsDifferentApplicationId()`
- 198 · 통과 · `rejectsInvalidGenerationTime()`
- 199 · 통과 · `rejectsMissingApplicationWithoutCreatingGuide()`

**GuidePersistenceServiceTests**

- 200 · 통과 · `failsSafelyIfAllGeneratedIdsCollide()`
- 201 · 통과 · `retriesIdCollisionWithoutChangingGenerationTimeOrInput()`

**GuideQueryServiceTests**

- 202 · 통과 · `hidesDatabaseErrorDetails()`
- 203 · 통과 · `missingGuideReturnsNotFound()`
- 204 · 통과 · `parsesStoredTextAndRestoresAuthoritativeRowMetadataWithoutWriting()`
- 205 · 통과 · `rejectsInvalidIdBeforeDatabase(Long) [1/3]`
- 206 · 통과 · `rejectsInvalidIdBeforeDatabase(Long) [2/3]`
- 207 · 통과 · `rejectsInvalidIdBeforeDatabase(Long) [3/3]`
- 208 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [1/8]`
- 209 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [2/8]`
- 210 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [3/8]`
- 211 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [4/8]`
- 212 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [5/8]`
- 213 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [6/8]`
- 214 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [7/8]`
- 215 · 통과 · `rejectsMalformedOrNonObjectTextWithoutLeakingIt(String) [8/8]`

</details>

## Spring 기동 · 1건

| 테스트 클래스 | 통과 | 실패 | 오류 | 건너뜀 | 시간(초) |
|---|---:|---:|---:|---:|---:|
| [EnterpriseApplicationTests](../backend/src/test/java/com/ssafy/enterprise/EnterpriseApplicationTests.java) | 1 | 0 | 0 | 0 | 10.505 |

<details>
<summary>Spring 기동 개별 테스트 1건 펼치기</summary>

**EnterpriseApplicationTests**

- 216 · 통과 · `contextLoads()`

</details>
