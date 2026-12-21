package com.lstrings.gtmusic.common.gui;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.value.BoolValue;
import com.cleanroommc.modularui.widgets.ToggleButton;

public class BusyToggleButton extends ToggleButton {

    private final AtomicBoolean pressed = new AtomicBoolean(false);
    private final AtomicBoolean busy = new AtomicBoolean(false);
    private final AtomicBoolean workDone = new AtomicBoolean(false);
    private final BooleanSupplier canRun;
    private final Runnable backgroundWork;
    private final Runnable clientFinish;

    public BusyToggleButton(BooleanSupplier canRun, Runnable backgroundWork, Runnable clientFinish) {
        this.canRun = canRun;
        this.backgroundWork = backgroundWork;
        this.clientFinish = clientFinish;
        value(BoolValue.wrapAtomic(this.pressed));
    }

    @Override
    public @NotNull Result onMousePressed(int mouseButton) {
        if (mouseButton != 0 || !this.canRun.getAsBoolean()) return Result.IGNORE;
        if (!this.busy.compareAndSet(false, true)) return Result.SUCCESS; // already running

        this.pressed.set(true);
        playClickSound();

        Thread t = new Thread(() -> {
            try {
                this.backgroundWork.run();
            } finally {
                this.workDone.set(true);
            }
        }, "BusyToggleButtonWorker");
        t.setDaemon(true);
        t.start();
        return Result.SUCCESS;
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (this.workDone.compareAndSet(true, false)) {
            try {
                this.clientFinish.run();
            } finally {
                this.pressed.set(false);
                this.busy.set(false);
            }
        }
    }
}
