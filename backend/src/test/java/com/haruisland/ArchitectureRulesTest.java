package com.haruisland;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.GeneralCodingRules;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.OneToOne;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RestController;

/**
 * CONVENTIONS.md의 공통 코드 규칙 중 기계로 확인할 수 있는 것을 검사한다.
 *
 * <p>규칙을 어기면 이 테스트가 실패하고, 어떤 클래스가 어떤 규칙을 어겼는지 알려 준다. 규칙의 이유는 각 규칙의 설명과 CONVENTIONS.md에
 * 있다. 규칙과 다르게 짜야 할 이유가 있으면 테스트를 고치기 전에 팀장과 먼저 이야기한다.
 */
@AnalyzeClasses(packages = "com.haruisland", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureRulesTest {

    private static final String ROOT = "com.haruisland.";

    /** 기능 패키지 이름. 새 기능 패키지를 만들면 여기에 추가한다. */
    private static final Set<String> FEATURES =
            Set.of("auth", "island", "world", "calendar", "chat", "media", "ai", "shop", "record", "admin");

    // ---------------------------------------------------------------- 기능 경계

    @ArchTest
    static final ArchRule 다른_기능은_공개_클래스로만_쓴다 = classes()
            .that()
            .resideInAPackage("com.haruisland..")
            .should(onlyUseOtherFeaturesThroughTheirPublicClasses())
            .allowEmptyShould(true)
            .because("다른 기능은 그 기능 패키지 바로 아래의 공개 클래스(XxxFacade)와 그것이 주고받는 record·이벤트로만 써야 한다."
                    + " 하위 패키지(controller, service, repository, dto)를 직접 쓰면 기능끼리 얽혀서 한쪽을 고칠 때 다른 쪽이 깨진다."
                    + " 예외: 다른 기능의 엔티티와 enum은 읽기용으로 참조할 수 있다");

    @ArchTest
    static final ArchRule 다른_기능의_엔티티는_조회만_한다 = classes()
            .that()
            .resideInAPackage("com.haruisland..")
            .should(onlyReadEntitiesOfOtherFeatures())
            .allowEmptyShould(true)
            .because("다른 기능의 엔티티는 읽기용으로만 참조한다. 부를 수 있는 것은 조회 메서드(get·is·has·display로 시작)뿐이다."
                    + " 값을 바꾸거나 만드는 일(예: User.signUpWithEmail, 정지·탈퇴)은 그 기능의 공개 클래스(XxxFacade)에 요청한다");

    @ArchTest
    static final ArchRule common은_기능에_의존하지_않는다 = noClasses()
            .that()
            .resideInAPackage("com.haruisland.common..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(FEATURES.stream().map(f -> ROOT + f + "..").toArray(String[]::new))
            .allowEmptyShould(true)
            .because("common은 모든 기능이 같이 쓰는 코드라서, 특정 기능을 알면 안 된다. 기능에만 필요한 코드는 그 기능 패키지에 둔다");

    @ArchTest
    static final ArchRule 컨트롤러는_리포지토리를_직접_쓰지_않는다 = noClasses()
            .that()
            .resideInAPackage("..controller..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("..repository..")
            .allowEmptyShould(true)
            .because("필요한 데이터는 서비스 안에서 다 꺼내 응답 record로 바꾼다 (open-in-view를 꺼 두어서 컨트롤러에서는 지연 로딩이 되지 않는다)");

    // ---------------------------------------------------------------- 시간

    @ArchTest
    static final ArchRule 현재_시각은_AppTime에서만_꺼낸다 = noClasses()
            .that()
            .resideOutsideOfPackage("com.haruisland.common.time..")
            .should()
            .callMethod(Instant.class, "now")
            .orShould()
            .callMethod(LocalDate.class, "now")
            .orShould()
            .callMethod(LocalDateTime.class, "now")
            .orShould()
            .callMethod(ZonedDateTime.class, "now")
            .orShould()
            .callMethod(OffsetDateTime.class, "now")
            .orShould()
            .callConstructor(Date.class)
            .orShould()
            .callMethod(System.class, "currentTimeMillis")
            .allowEmptyShould(true)
            .because("현재 시각과 오늘 날짜는 AppTime(now(), today())에서만 꺼낸다."
                    + " 서버 시간대가 UTC라서 직접 부르면 한국 시간 오전 0~9시에 하루 전 날짜가 나오고, 테스트에서 시각을 고정할 수도 없다");

    @ArchTest
    static final ArchRule LocalDateTime을_쓰지_않는다 = noClasses()
            .should()
            .dependOnClassesThat(assignableTo(LocalDateTime.class))
            .allowEmptyShould(true)
            .because("시각은 Instant(DB는 timestamptz), 날짜만 필요하면 LocalDate를 쓴다."
                    + " 시간대가 없는 LocalDateTime은 서버·DB·브라우저 시간대가 다를 때 9시간 밀린다");

    // ---------------------------------------------------------------- 엔티티

    @ArchTest
    static final ArchRule enum_필드는_문자열로_저장한다 = fields().that()
            .areDeclaredInClassesThat()
            .areAnnotatedWith(Entity.class)
            .or()
            .areDeclaredInClassesThat()
            .areAnnotatedWith(MappedSuperclass.class)
            .or()
            .areDeclaredInClassesThat()
            .areAnnotatedWith(Embeddable.class)
            .should(storeEnumsAsStrings())
            .allowEmptyShould(true)
            .because("enum 필드에는 @Enumerated(EnumType.STRING)을 붙인다."
                    + " 붙이지 않으면 순서 번호로 저장돼서, 값 하나를 중간에 끼우기만 해도 기존 데이터의 뜻이 바뀐다");

    @ArchTest
    static final ArchRule 연관_관계는_지연_로딩이다 = fields().that()
            .areAnnotatedWith(ManyToOne.class)
            .or()
            .areAnnotatedWith(OneToOne.class)
            .should(beLazy())
            .allowEmptyShould(true)
            .because("@ManyToOne, @OneToOne에는 fetch = FetchType.LAZY를 붙인다."
                    + " JPA 기본값은 즉시 로딩이라, 붙이지 않으면 조회할 때마다 연관 테이블까지 함께 읽는다");

    @ArchTest
    static final ArchRule 엔티티에는_setter를_두지_않는다 = methods()
            .that()
            .areDeclaredInClassesThat()
            .areAnnotatedWith(Entity.class)
            .and()
            .arePublic()
            .should()
            .haveNameNotMatching("set[A-Z].*")
            .allowEmptyShould(true)
            .because("엔티티 값은 changeTitle(...)처럼 뜻이 있는 메서드로만 바꾼다. Lombok의 @Setter, @Data를 엔티티에 쓰지 않는다");

    // ---------------------------------------------------------------- 그 밖

    @ArchTest
    static final ArchRule 컨트롤러에_Transactional을_두지_않는다 = noClasses()
            .that()
            .areAnnotatedWith(RestController.class)
            .or()
            .areAnnotatedWith(Controller.class)
            .should()
            .beAnnotatedWith(Transactional.class)
            .orShould(haveTransactionalMethods())
            .allowEmptyShould(true)
            .because("@Transactional은 서비스 계층에만 둔다. 컨트롤러에 두면 JSON으로 바꾸는 동안에도 DB 연결을 붙잡는다");

    @ArchTest
    static final ArchRule 표준_출력을_쓰지_않는다 = GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS
            .allowEmptyShould(true)
            .because("System.out.println과 e.printStackTrace() 대신 @Slf4j의 log를 쓴다. 표준 출력에는 요청 ID가 찍히지 않는다");

    // ---------------------------------------------------------------- 조건

    private static String featureOf(JavaClass javaClass) {
        String name = javaClass.getPackageName();
        if (!name.startsWith(ROOT)) {
            return null;
        }
        String first = name.substring(ROOT.length()).split("\\.")[0];
        return FEATURES.contains(first) ? first : null;
    }

    private static ArchCondition<JavaClass> onlyUseOtherFeaturesThroughTheirPublicClasses() {
        return new ArchCondition<>("다른 기능의 하위 패키지를 직접 쓰지 않는다") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                String originFeature = featureOf(origin);
                origin.getDirectDependenciesFromSelf().forEach(dependency -> {
                    JavaClass target = dependency.getTargetClass();
                    String targetFeature = featureOf(target);
                    if (targetFeature == null || targetFeature.equals(originFeature)) {
                        return;
                    }
                    boolean publicClass = target.getPackageName().equals(ROOT + targetFeature);
                    boolean readableModel = target.isAnnotatedWith(Entity.class) || target.isEnum();
                    if (!publicClass && !readableModel) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                });
            }
        };
    }

    private static final java.util.regex.Pattern READ_ONLY_METHOD =
            java.util.regex.Pattern.compile("^(get|is|has|display)[A-Z].*");

    private static ArchCondition<JavaClass> onlyReadEntitiesOfOtherFeatures() {
        return new ArchCondition<>("다른 기능의 엔티티에서 조회 메서드만 부른다") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                String originFeature = featureOf(origin);
                java.util.stream.Stream.concat(
                                origin.getMethodCallsFromSelf().stream(), origin.getConstructorCallsFromSelf().stream())
                        .forEach(call -> {
                            JavaClass owner = call.getTargetOwner();
                            String ownerFeature = featureOf(owner);
                            if (ownerFeature == null
                                    || ownerFeature.equals(originFeature)
                                    || !owner.isAnnotatedWith(Entity.class)) {
                                return;
                            }
                            if (call.getName().equals("<init>")
                                    || !READ_ONLY_METHOD.matcher(call.getName()).matches()) {
                                events.add(SimpleConditionEvent.violated(call, call.getDescription()));
                            }
                        });
            }
        };
    }

    private static ArchCondition<JavaField> storeEnumsAsStrings() {
        return new ArchCondition<>("@Enumerated(EnumType.STRING)이 붙어 있다") {
            @Override
            public void check(JavaField field, ConditionEvents events) {
                if (!field.getRawType().isEnum()) {
                    return;
                }
                boolean asString = field.isAnnotatedWith(Enumerated.class)
                        && field.getAnnotationOfType(Enumerated.class).value() == EnumType.STRING;
                if (!asString) {
                    events.add(SimpleConditionEvent.violated(
                            field, field.getFullName() + "에 @Enumerated(EnumType.STRING)이 없다"));
                }
            }
        };
    }

    private static ArchCondition<JavaField> beLazy() {
        return new ArchCondition<>("fetch = FetchType.LAZY다") {
            @Override
            public void check(JavaField field, ConditionEvents events) {
                FetchType fetch = field.isAnnotatedWith(ManyToOne.class)
                        ? field.getAnnotationOfType(ManyToOne.class).fetch()
                        : field.getAnnotationOfType(OneToOne.class).fetch();
                if (fetch != FetchType.LAZY) {
                    events.add(
                            SimpleConditionEvent.violated(field, field.getFullName() + "에 fetch = FetchType.LAZY가 없다"));
                }
            }
        };
    }

    private static ArchCondition<JavaClass> haveTransactionalMethods() {
        return new ArchCondition<>("@Transactional 메서드를 가진다") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                javaClass.getMethods().stream()
                        .filter(method -> method.isAnnotatedWith(Transactional.class))
                        .forEach(method -> events.add(
                                SimpleConditionEvent.satisfied(method, method.getFullName() + "에 @Transactional이 있다")));
            }
        };
    }
}
