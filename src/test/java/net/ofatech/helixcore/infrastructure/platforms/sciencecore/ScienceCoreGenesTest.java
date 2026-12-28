package net.ofatech.helixcore.infrastructure.platforms.sciencecore;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.helixcore.application.genetics.GeneChanges;
import net.ofatech.helixcore.application.genetics.GeneSickness;
import net.ofatech.helixcore.domain.model.genetics.GeneExposure;
import net.ofatech.helixcore.domain.ports.GeneExposureStore;
import net.ofatech.sciencecore.api.RadiationApi;
import net.ofatech.sciencecore.api.RadiationNote;
import net.ofatech.sciencecore.api.ScienceCoreApi;
import net.ofatech.sciencecore.api.ScienceCoreEvents;
import net.ofatech.sciencecore.domain.event.RadiationCleared;
import net.ofatech.sciencecore.domain.event.RadiationTreated;
import net.ofatech.sciencecore.domain.event.Subscription;
import net.ofatech.sciencecore.domain.model.PlayerId;
import net.ofatech.sciencecore.domain.model.radiation.Dose;
import net.ofatech.sciencecore.domain.model.radiation.Stage;
import net.ofatech.sciencecore.domain.result.Result;
import org.junit.jupiter.api.Test;

class ScienceCoreGenesTest {

    private static final UUID ANA = new UUID(0, 1);
    private static final PlayerId THERE = PlayerId.of(ANA);
    private static final net.ofatech.controlcore.domain.model.PlayerId HERE =
            net.ofatech.controlcore.domain.model.PlayerId.of(ANA);
    private static final Dose ILL = new Dose(3, Stage.ILLNESS, 600, 0, 0, false, 0);
    private static final Dose TREATED = new Dose(0.7, Stage.ILLNESS, 600, 0, 0, false, 0, true);

    private final Map<net.ofatech.controlcore.domain.model.PlayerId, GeneExposure> filed = new HashMap<>();
    private final Map<Class<?>, Consumer<Object>> heard = new HashMap<>();
    private final Map<Class<?>, Object> offered = new HashMap<>();
    private Dose dose = ILL;
    private boolean online = true;
    private boolean onHold;
    private boolean holdUnread;
    private int rolls;
    private int closed;
    private final java.util.List<Runnable> onStop = new java.util.ArrayList<>();

    // No roll ever hits, so the genes themselves are never asked.
    private final GeneChanges changes = new GeneChanges(
            null,
            new GeneExposureStore() {
                @Override
                public GeneExposure load(net.ofatech.controlcore.domain.model.PlayerId player) {
                    return filed.getOrDefault(player, GeneExposure.NONE);
                }

                @Override
                public boolean save(net.ofatech.controlcore.domain.model.PlayerId player, GeneExposure exposure) {
                    filed.put(player, exposure);
                    return true;
                }
            },
            () -> true,
            () -> 0.01,
            () -> {
                rolls++;
                return 1;
            },
            Clock.systemUTC(),
            null);
    private final GeneSickness genes = new GeneSickness(changes);

    private void start() {
        RadiationApi radiation = fake(RadiationApi.class, (name, args) -> {
            boolean hold = name.equals("onHold");
            if (!online || hold && holdUnread) {
                return Result.failure(net.ofatech.sciencecore.domain.result.Error.notFound(
                        "Radiation.NotOnline", net.ofatech.controlcore.domain.model.text.Text.of("away")));
            }
            return Result.success(hold ? (Object) onHold : dose);
        });
        ScienceCoreEvents events = new ScienceCoreEvents() {
            @Override
            @SuppressWarnings("unchecked")
            public <E extends net.ofatech.sciencecore.domain.event.DomainEvent> Subscription subscribe(
                    Class<E> type, Consumer<? super E> listener) {
                heard.put(type, event -> listener.accept((E) event));
                return () -> closed++;
            }
        };
        ScienceCoreApi science =
                fake(ScienceCoreApi.class, (name, args) -> name.equals("radiation") ? radiation : events);
        ScienceCoreLink.start(
                new LinkContext() {
                    @Override
                    public <E extends DomainEvent> void subscribe(Class<E> type, Consumer<? super E> listener) {}

                    @Override
                    public <S> void offer(Class<S> service, int priority, S provider) {
                        offered.put(service, provider);
                    }

                    @Override
                    public void run(Runnable work) {
                        work.run();
                    }

                    @Override
                    public void onStop(Runnable cleanup) {
                        onStop.add(cleanup);
                    }
                },
                null,
                null,
                science,
                air -> {},
                genes);
    }

    private void seconds(int count) {
        for (int i = 0; i < count; i++) {
            genes.second(HERE);
        }
    }

    private void warned(int waited) {
        filed.put(HERE, new GeneExposure(true, waited, true, false, 0));
    }

    @Test
    void theRollComesAlsoWhenTheDoseIsGoneAndThePlayerHasBeenAway() {
        start();
        warned(590);
        dose = Dose.NONE;
        changes.left(HERE);

        seconds(10);

        assertThat(rolls).isEqualTo(1);
    }

    @Test
    void theWaitStandsStillWhileTheSicknessIsOnHold() {
        start();
        warned(599);
        onHold = true;

        seconds(5);

        assertThat(rolls).isZero();
        onHold = false;
        seconds(1);
        assertThat(rolls).isEqualTo(1);
    }

    @Test
    void theWaitStandsStillOnHoldAlsoAfterTheSicknessHasEnded() {
        start();
        warned(590);
        dose = Dose.NONE;
        onHold = true;

        seconds(20);

        assertThat(filed.get(HERE).waited()).isEqualTo(590);
        onHold = false;
        seconds(10);
        assertThat(rolls).isEqualTo(1);
    }

    @Test
    void aSecondWhoseHoldCannotBeReadDoesNotCount() {
        start();
        warned(599);
        holdUnread = true;

        seconds(5);

        assertThat(filed.get(HERE)).isEqualTo(new GeneExposure(true, 599, true, false, 0));
    }

    @Test
    void aPlayerWhoseDoseCannotBeReadIsLeftAsTheyAre() {
        start();
        warned(599);
        online = false;

        seconds(5);

        assertThat(filed.get(HERE)).isEqualTo(new GeneExposure(true, 599, true, false, 0));
    }

    @Test
    void anAdminsClearCancelsTheRoll() {
        start();
        warned(590);

        heard.get(RadiationCleared.class).accept(new RadiationCleared(THERE));
        dose = Dose.NONE;
        seconds(20);

        assertThat(rolls).isZero();
    }

    @Test
    void medicineCancelsTheRollAlsoWhenItEndsTheSickness() {
        start();
        warned(590);

        heard.get(RadiationTreated.class).accept(new RadiationTreated(THERE));
        dose = Dose.NONE;
        seconds(20);

        assertThat(rolls).isZero();
    }

    @Test
    void aTreatedSicknessCountsAlsoWhenTheEventWasMissed() {
        start();
        warned(599);
        dose = TREATED;

        seconds(1);
        dose = ILL;
        seconds(5);

        assertThat(rolls).isZero();
    }

    @Test
    void theDoseScreenWarnsOnlyWhileNothingIsDecided() {
        start();
        RadiationNote note = (RadiationNote) offered.get(RadiationNote.class);
        assertThat(note).isNotNull();
        assertThat(note.note(THERE)).isEmpty();
        warned(10);
        changes.left(HERE);
        assertThat(note.note(THERE)).isPresent();

        changes.medicine(HERE);

        assertThat(note.note(THERE)).isEmpty();
    }

    @Test
    void aStoppedLinkReadsAndHearsNothing() {
        start();
        warned(599);

        onStop.forEach(Runnable::run);
        seconds(5);

        assertThat(rolls).isZero();
        assertThat(closed).isEqualTo(2);
    }

    private static <T> T fake(Class<T> type, java.util.function.BiFunction<String, Object[], Object> answers) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(),
                new Class<?>[] {type},
                (proxy, method, args) -> answers.apply(method.getName(), args)));
    }
}
