package lt.ktu.paskutinisatsiskaitymas.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/** EDT-owned Memento caretaker: stores saved selections in undo order without reading their contents. */
final class SelectionHistory {
    private final Deque<SelectionMemento> mementos = new ArrayDeque<>();

    void push(SelectionMemento memento) {
        mementos.push(Objects.requireNonNull(memento, "memento"));
    }

    SelectionMemento pop() {
        if (mementos.isEmpty()) {
            throw new IllegalStateException("Nothing to undo");
        }
        return mementos.pop();
    }

    boolean canUndo() {
        return !mementos.isEmpty();
    }

    void clear() {
        mementos.clear();
    }
}
