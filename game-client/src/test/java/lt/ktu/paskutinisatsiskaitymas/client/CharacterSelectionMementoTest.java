package lt.ktu.paskutinisatsiskaitymas.client;

import lt.ktu.paskutinisatsiskaitymas.protocol.SelectCharacter;
import lt.ktu.paskutinisatsiskaitymas.protocol.StatAllocation;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Modifier;
import static org.junit.jupiter.api.Assertions.*;

class CharacterSelectionMementoTest {
    private final CharacterSelection selection = new CharacterSelection();
    private final SelectionHistory history = new SelectionHistory();

    private void select(String character) {
        SelectionMemento before = selection.save();
        selection.select(character);
        history.push(before);
    }

    private void changeStat(SelectableStat stat, int value) {
        SelectionMemento before = selection.save();
        selection.changeStat(stat, value);
        history.push(before);
    }

    private void undo() {
        if (history.canUndo()) {
            selection.restore(history.pop());
        }
    }

    @Test
    void mixedChangesRestoreCharacterAndItsCustomizedStatsExactly() {
        changeStat(SelectableStat.HEALTH, 75);
        changeStat(SelectableStat.SPEED, 125);
        StatAllocation custom = selection.stats();
        select("GOGIS");
        assertEquals(StatAllocation.DEFAULT, selection.stats());
        changeStat(SelectableStat.JUMP_HEIGHT, 50);
        undo();
        assertEquals("GOGIS", selection.selectedCharacter());
        assertEquals(StatAllocation.DEFAULT, selection.stats());
        undo();
        assertEquals(SelectCharacter.DEFAULT_CHARACTER, selection.selectedCharacter());
        assertEquals(custom, selection.stats());
        undo();
        assertEquals(new StatAllocation(75, 100, 100), selection.stats());
        changeStat(SelectableStat.JUMP_HEIGHT, 125);
        undo();
        undo();
        assertEquals(StatAllocation.DEFAULT, selection.stats());
        assertEquals(SelectCharacter.DEFAULT_CHARACTER, selection.selectedCharacter());
        assertFalse(history.canUndo());
    }

    @Test
    void mementoKeepsTheStateFromWhenItWasSaved() {
        SelectionMemento saved = selection.save();
        selection.select("VACIJUS");
        selection.changeStat(SelectableStat.SPEED, 75);
        selection.restore(saved);
        assertEquals(SelectCharacter.DEFAULT_CHARACTER, selection.selectedCharacter());
        assertEquals(StatAllocation.DEFAULT, selection.stats());
    }

    @Test
    void mementoCanBeRestoredRepeatedly() {
        selection.select("JURGELINIS");
        SelectionMemento saved = selection.save();
        selection.select("GOGIS");
        selection.restore(saved);
        selection.select("VACIJUS");
        selection.restore(saved);
        assertEquals("JURGELINIS", selection.selectedCharacter());
    }

    @Test
    void mementoStateIsHiddenFromEveryClassButTheOriginator() {
        assertEquals(0, SelectionMemento.class.getDeclaredMethods().length);
        Class<? extends SelectionMemento> snapshot = selection.save().getClass();
        assertEquals(CharacterSelection.class, snapshot.getEnclosingClass());
        assertTrue(Modifier.isPrivate(snapshot.getModifiers()));
        for (var field : snapshot.getDeclaredFields()) {
            assertTrue(Modifier.isPrivate(field.getModifiers()), field.getName());
        }
    }

    @Test
    void foreignOrForgedMementosAreRejectedWithoutChangingState() {
        CharacterSelection other = new CharacterSelection();
        other.select("GOGIS");
        SelectionMemento foreign = other.save();
        selection.select("VACIJUS");
        assertThrows(IllegalArgumentException.class, () -> selection.restore(foreign));
        assertThrows(IllegalArgumentException.class, () -> selection.restore(new SelectionMemento() { }));
        assertThrows(NullPointerException.class, () -> selection.restore(null));
        assertEquals("VACIJUS", selection.selectedCharacter());
    }

    @Test
    void invalidStatsCannotMutateOriginatorOrEnterHistory() {
        for (int value : new int[]{45, 51, 105, 155, Integer.MAX_VALUE}) {
            assertThrows(IllegalArgumentException.class, () -> changeStat(SelectableStat.HEALTH, value));
            assertEquals(StatAllocation.DEFAULT, selection.stats());
            assertFalse(history.canUndo());
        }
    }

    @Test
    void invalidSelectionsDoNotChangeTheOriginatorOrEnterHistory() {
        select("VACIJUS");
        assertThrows(IllegalArgumentException.class, () -> select("UNKNOWN"));
        assertThrows(IllegalArgumentException.class, () -> select(null));
        assertEquals("VACIJUS", selection.selectedCharacter());
        undo();
        assertEquals(SelectCharacter.DEFAULT_CHARACTER, selection.selectedCharacter());
        assertFalse(history.canUndo());
    }

    @Test
    void multipleChangesUndoInReverseOrderBackToTheDefault() {
        select("VACIJUS");
        select("JURGELINIS");
        select("GOGIS");
        assertTrue(history.canUndo());
        undo();
        assertEquals("JURGELINIS", selection.selectedCharacter());
        undo();
        assertEquals("VACIJUS", selection.selectedCharacter());
        undo();
        assertEquals(SelectCharacter.DEFAULT_CHARACTER, selection.selectedCharacter());
        assertFalse(history.canUndo());
    }

    @Test
    void emptyHistoryCannotPopAndUndoDoesNothing() {
        assertThrows(IllegalStateException.class, history::pop);
        assertThrows(NullPointerException.class, () -> history.push(null));
        assertDoesNotThrow(this::undo);
        assertFalse(history.canUndo());
        assertEquals(SelectCharacter.DEFAULT_CHARACTER, selection.selectedCharacter());
    }

    @Test
    void clearingHistoryRetainsTheChoiceAsTheNewBaseline() {
        select("VACIJUS");
        changeStat(SelectableStat.SPEED, 75);
        history.clear();
        undo();
        assertEquals("VACIJUS", selection.selectedCharacter());
        assertFalse(history.canUndo());
        select("GOGIS");
        undo();
        assertEquals("VACIJUS", selection.selectedCharacter());
        assertEquals(new StatAllocation(100, 75, 100), selection.stats());
        assertFalse(history.canUndo());
    }

    @Test
    void newSelectionAfterUndoKeepsOnlyTheRemainingHistory() {
        select("VACIJUS");
        select("GOGIS");
        undo();
        select("JURGELINIS");
        undo();
        assertEquals("VACIJUS", selection.selectedCharacter());
        undo();
        assertEquals(SelectCharacter.DEFAULT_CHARACTER, selection.selectedCharacter());
        assertFalse(history.canUndo());
    }
}
