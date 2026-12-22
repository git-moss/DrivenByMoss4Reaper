// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.framework.daw;

import de.mossgrabers.framework.controller.color.ColorEx;
import de.mossgrabers.framework.daw.clip.INoteClip;
import de.mossgrabers.framework.daw.clip.IStepInfo;
import de.mossgrabers.framework.daw.clip.NoteOccurrenceType;
import de.mossgrabers.framework.daw.clip.NotePosition;
import de.mossgrabers.framework.daw.clip.StepState;
import de.mossgrabers.framework.daw.constants.Resolution;
import de.mossgrabers.framework.daw.constants.TransportConstants;
import de.mossgrabers.reaper.communication.Processor;

import java.util.ArrayList;
import java.util.List;


/**
 * Proxy to the Bitwig Cursor clip.
 *
 * @author Jürgen Moßgraber
 */
public class CursorClipImpl extends BaseImpl implements INoteClip
{
    private static final String         PATH_NOTE    = "note/";
    private static final StepInfoImpl   EMPTY_STEP   = new StepInfoImpl ();
    /** Compensates rounding errors of note positions (e.g. triplets). */
    private static final double         STEP_EPSILON = 0.001;

    private boolean                     exists       = false;
    private double                      clipStart    = -1;
    private double                      clipEnd      = -1;
    private boolean                     isLooped     = false;
    private ColorEx                     color;
    private double                      playPosition = -1;
    private final int                   numSteps;
    private final int                   numRows;
    private double                      stepLength;
    private final List<Note>            notes        = new ArrayList<> ();
    private final StepInfoImpl [] [] [] data;
    private int                         editPage     = 0;
    private int                         maxPage      = 1;
    private final List<NotePosition>    editSteps    = new ArrayList<> ();


    /**
     * Constructor.
     *
     * @param dataSetup Some configuration variables
     * @param numSteps The number of steps of the clip to monitor
     * @param numRows The number of note rows of the clip to monitor
     */
    public CursorClipImpl (final DataSetupEx dataSetup, final int numSteps, final int numRows)
    {
        super (dataSetup);

        this.numSteps = numSteps;
        this.numRows = numRows;
        this.stepLength = 1.0 / 4.0; // 16th

        this.data = new StepInfoImpl [16] [this.numSteps] [];
        for (int channel = 0; channel < 16; channel++)
        {
            for (int step = 0; step < this.numSteps; step++)
            {
                this.data[channel][step] = new StepInfoImpl [this.numRows];
                for (int row = 0; row < this.numRows; row++)
                    this.data[channel][step][row] = new StepInfoImpl ();
            }
        }
    }


    /** {@inheritDoc} */
    @Override
    public void enableObservers (final boolean enable)
    {
        this.sender.enableUpdates (Processor.CLIP, enable);
    }


    /** {@inheritDoc} */
    @Override
    public boolean doesExist ()
    {
        return this.exists;
    }


    /**
     * Set the exists state.
     *
     * @param exists True if a selected clip exists
     */
    public void setExistsValue (final boolean exists)
    {
        this.exists = exists;
    }


    /** {@inheritDoc}} */
    @Override
    public void setName (final String name)
    {
        this.sendOSC ("name", name);
    }


    /** {@inheritDoc} */
    @Override
    public void setColor (final ColorEx color)
    {
        final int [] rgb = color.toIntRGB255 ();
        this.sendOSC ("color", "RGB(" + rgb[0] + "," + rgb[1] + "," + rgb[2] + ")");
    }


    /**
     * Set clip color value.
     *
     * @param color Array with 3 elements: red, green, blue (0..1)
     */
    public void setColorValue (final double [] color)
    {
        this.color = new ColorEx (color);
    }


    /** {@inheritDoc} */
    @Override
    public ColorEx getColor ()
    {
        return this.color;
    }


    /** {@inheritDoc} */
    @Override
    public double getPlayStart ()
    {
        return this.clipStart;
    }


    /** {@inheritDoc} */
    @Override
    public void setPlayStart (final double start)
    {
        this.clipStart = start;
        this.sendOSC ("start", this.clipStart);
        this.updateNoteData ();
    }


    /** {@inheritDoc} */
    @Override
    public void changePlayStart (final int control, final boolean slow)
    {
        if (this.clipStart == -1)
            return;

        final boolean increase = this.valueChanger.isIncrease (control);
        final double frac = slow ? TransportConstants.INC_FRACTION_TIME_SLOW : TransportConstants.INC_FRACTION_TIME;
        this.setPlayStart (increase ? this.clipStart + frac : Math.max (this.clipStart - frac, 0.0));
    }


    /** {@inheritDoc} */
    @Override
    public double getPlayEnd ()
    {
        return this.clipEnd;
    }


    /** {@inheritDoc} */
    @Override
    public void setPlayEnd (final double end)
    {
        this.clipEnd = end;
        this.sendOSC ("end", this.clipEnd);
        this.updateNoteData ();
    }


    /** {@inheritDoc} */
    @Override
    public void changePlayEnd (final int control, final boolean slow)
    {
        if (this.clipEnd == -1)
            return;

        final boolean increase = this.valueChanger.isIncrease (control);
        final double frac = slow ? TransportConstants.INC_FRACTION_TIME_SLOW : TransportConstants.INC_FRACTION_TIME;
        this.setPlayEnd (increase ? this.clipEnd + frac : Math.max (this.clipEnd - frac, 0.0));
    }


    /** {@inheritDoc} */
    @Override
    public void setPlayRange (final double start, final double end)
    {
        if (this.clipStart == -1)
            return;

        // The values are relative to the current start of the clip. The clip is trimmed, its
        // content keeps the position
        this.clipEnd = this.clipStart + end;
        this.clipStart += start;
        this.sendOSC ("range", start + " " + end);
        this.updateNoteData ();
    }


    /**
     * Calculate the number of available pages.
     */
    private void calcPages ()
    {
        final double length = this.clipEnd - this.clipStart;
        final double pageLength = this.numSteps * this.stepLength;
        this.maxPage = (int) Math.ceil (length / pageLength);
        // Make sure the page is inside the new range
        this.editPage = Math.clamp (this.editPage, 0, Math.max (this.maxPage - 1, 0));
    }


    /** {@inheritDoc} */
    @Override
    public double getLoopStart ()
    {
        return 0.0;
    }


    /** {@inheritDoc} */
    @Override
    public void setLoopStart (final double start)
    {
        // There is no separate loop range in a Reaper clip, see setPlayRange which needs to be
        // called
        // as well
    }


    /** {@inheritDoc} */
    @Override
    public void changeLoopStart (final int control, final boolean slow)
    {
        this.changePlayStart (control, slow);
    }


    /** {@inheritDoc} */
    @Override
    public double getLoopLength ()
    {
        return this.getPlayEnd () - this.getPlayStart ();
    }


    /** {@inheritDoc} */
    @Override
    public void setLoopLength (final double length)
    {
        this.setPlayEnd (this.getPlayStart () + length);
    }


    /** {@inheritDoc} */
    @Override
    public void changeLoopLength (final int control, final boolean slow)
    {
        this.changePlayEnd (control, slow);
    }


    /** {@inheritDoc} */
    @Override
    public boolean isLoopEnabled ()
    {
        return this.isLooped;
    }


    /** {@inheritDoc} */
    @Override
    public void setLoopEnabled (final boolean enable)
    {
        this.sendOSC ("loop", enable);
    }


    /**
     * Set the loop enabled state.
     *
     * @param isLoopEnabled True to enable
     */
    public void setLoopEnabledState (final boolean isLoopEnabled)
    {
        this.isLooped = isLoopEnabled;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isShuffleEnabled ()
    {
        // Not supported
        return false;
    }


    /** {@inheritDoc} */
    @Override
    public void setShuffleEnabled (final boolean enable)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public String getFormattedAccent ()
    {
        return Math.round (this.getAccent () * 10000) / 100 + "%";
    }


    /** {@inheritDoc} */
    @Override
    public double getAccent ()
    {
        // Not supported
        return 1;
    }


    /** {@inheritDoc} */
    @Override
    public void resetAccent ()
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void changeAccent (final int control, final boolean slow)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public int getNumSteps ()
    {
        return this.numSteps;
    }


    /** {@inheritDoc} */
    @Override
    public int getNumRows ()
    {
        return this.numRows;
    }


    /** {@inheritDoc} */
    @Override
    public int getCurrentStep ()
    {
        if (this.playPosition == -1)
            return -1;

        // Should never happen but who knows...
        final double offset = this.playPosition - this.clipStart;
        if (offset < 0)
            return -1;
        return (int) Math.floor (offset / this.stepLength);
    }


    /** {@inheritDoc} */
    @Override
    public StepInfoImpl getStep (final NotePosition notePosition)
    {
        final int channel = notePosition.getChannel ();
        final int step = notePosition.getStep ();
        final int row = notePosition.getNote ();

        synchronized (this.notes)
        {
            if (step < 0 || row < 0 || step >= this.data[channel].length || row >= this.data[channel][step].length)
                return EMPTY_STEP;
            return this.data[channel][step][row];
        }
    }


    /** {@inheritDoc} */
    @Override
    public void toggleStep (final NotePosition notePosition, final int velocity)
    {
        final int step = notePosition.getStep ();
        final int row = notePosition.getNote ();
        final double pos = (step + this.editPage * this.numSteps) * this.stepLength;
        this.sendOSC (PATH_NOTE + row + "/toggle", pos + " " + this.stepLength + " " + velocity + " " + notePosition.getChannel () + " 0 " + this.stepLength);
    }


    /** {@inheritDoc} */
    @Override
    public void setStep (final NotePosition notePosition, final IStepInfo noteStep)
    {
        this.setStep (notePosition, (int) (noteStep.getVelocity () * 127.0), noteStep.getDuration ());
    }


    /** {@inheritDoc} */
    @Override
    public void setStep (final NotePosition notePosition, final int velocity, final double duration)
    {
        final int step = notePosition.getStep ();
        final int row = notePosition.getNote ();
        final double pos = (step + this.editPage * this.numSteps) * this.stepLength;
        this.sendOSC (PATH_NOTE + row + "/set", pos + " " + duration + " " + velocity + " " + notePosition.getChannel () + " 0 " + this.stepLength);
    }


    /**
     * Update the values of an existing note.
     *
     * @param notePosition The position of the note
     * @param velocity The velocity of the note
     * @param duration The length of the note
     * @param isMuted True if the note is muted
     */
    public void updateStep (final NotePosition notePosition, final int velocity, final double duration, final boolean isMuted)
    {
        final int step = notePosition.getStep ();
        final int row = notePosition.getNote ();
        final double pos = (step + this.editPage * this.numSteps) * this.stepLength;
        this.sendOSC (PATH_NOTE + row + "/update", pos + " " + duration + " " + velocity + " " + notePosition.getChannel () + " " + (isMuted ? "1 " : "0 ") + this.stepLength);
    }


    /** {@inheritDoc} */
    @Override
    public void changeStepMuteState (final NotePosition notePosition, final int control)
    {
        this.updateStepMuteState (notePosition, this.valueChanger.isIncrease (control));
    }


    /** {@inheritDoc} */
    @Override
    public void updateStepMuteState (final NotePosition notePosition, final boolean isMuted)
    {
        final StepInfoImpl stepInfo = this.getStep (notePosition);
        if (stepInfo.getState () == StepState.OFF)
            return;

        stepInfo.setMuted (isMuted);
        if (this.editSteps.isEmpty ())
        {
            final double velocity = stepInfo.getVelocity ();
            this.updateStep (notePosition, (int) (velocity * 127), stepInfo.getDuration (), isMuted);
        }
    }


    /** {@inheritDoc} */
    @Override
    public void changeStepDuration (final NotePosition notePosition, final int control)
    {
        final IStepInfo info = this.getStep (notePosition);
        final boolean increase = this.valueChanger.isIncrease (control);
        final double res = Resolution.RES_1_32.getValue ();
        this.updateStepDuration (notePosition, Math.max (0, info.getDuration () + (increase ? res : -res)));
    }


    /** {@inheritDoc} */
    @Override
    public void updateStepDuration (final NotePosition notePosition, final double duration)
    {
        // Duration of 0 fully deletes the note
        if (duration == 0)
            return;

        final StepInfoImpl stepInfo = this.getStep (notePosition);
        if (stepInfo.getState () == StepState.OFF)
            return;

        stepInfo.setDuration (duration);
        if (this.editSteps.isEmpty ())
        {
            final double velocity = stepInfo.getVelocity ();
            this.updateStep (notePosition, (int) (velocity * 127), duration, stepInfo.isMuted ());
        }
    }


    /** {@inheritDoc} */
    @Override
    public void changeStepVelocity (final NotePosition notePosition, final int control)
    {
        final IStepInfo info = this.getStep (notePosition);
        final double velocity = info.getVelocity () + this.valueChanger.toNormalizedValue ((int) this.valueChanger.calcKnobChange (control));
        this.updateStepVelocity (notePosition, Math.clamp (velocity, 0, 1.0));
    }


    /** {@inheritDoc} */
    @Override
    public void updateStepVelocity (final NotePosition notePosition, final double velocity)
    {
        final int midiVelocity = (int) (velocity * 127);

        // Velocity of 0 fully deletes the note
        if (midiVelocity == 0)
            return;

        final StepInfoImpl stepInfo = this.getStep (notePosition);
        if (stepInfo.getState () == StepState.OFF)
            return;

        stepInfo.setVelocity (velocity);
        if (this.editSteps.isEmpty ())
        {
            final double duration = stepInfo.getDuration ();
            this.updateStep (notePosition, midiVelocity, duration, stepInfo.isMuted ());
        }
    }


    /** {@inheritDoc} */
    @Override
    public void changeStepReleaseVelocity (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void updateStepReleaseVelocity (final NotePosition notePosition, final double releaseVelocity)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void changeStepPressure (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void updateStepPressure (final NotePosition notePosition, final double pressure)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void changeStepTimbre (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void updateStepTimbre (final NotePosition notePosition, final double timbre)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void changeStepPan (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void updateStepPan (final NotePosition notePosition, final double panning)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void changeStepTranspose (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void updateStepTranspose (final NotePosition notePosition, final double semitones)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public double getStepTransposeRange ()
    {
        // Not used
        return 96;
    }


    /** {@inheritDoc} */
    @Override
    public void updateStepGain (final NotePosition notePosition, final double gain)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void changeStepGain (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepVelocitySpread (final NotePosition notePosition, final double velocitySpread)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void changeStepVelocitySpread (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepIsChanceEnabled (final NotePosition notePosition, final boolean isEnabled)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepChance (final NotePosition notePosition, final double chance)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void changeStepChance (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepIsOccurrenceEnabled (final NotePosition notePosition, final boolean isEnabled)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void setStepPrevNextOccurrence (final NotePosition notePosition, final boolean increase)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void setStepOccurrence (final NotePosition notePosition, final NoteOccurrenceType occurrence)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepIsRecurrenceEnabled (final NotePosition notePosition, final boolean isEnabled)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepRecurrenceLength (final NotePosition notePosition, final int recurrenceLength)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepRecurrenceMask (final NotePosition notePosition, final int mask)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void changeStepRecurrenceLength (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepIsRepeatEnabled (final NotePosition notePosition, final boolean isEnabled)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepRepeatCount (final NotePosition notePosition, final int value)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void changeStepRepeatCount (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepRepeatCurve (final NotePosition notePosition, final double value)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void changeStepRepeatCurve (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepRepeatVelocityCurve (final NotePosition notePosition, final double value)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void changeStepRepeatVelocityCurve (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void updateStepRepeatVelocityEnd (final NotePosition notePosition, final double value)
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void changeStepRepeatVelocityEnd (final NotePosition notePosition, final int control)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public void startEdit (final List<NotePosition> editSteps)
    {
        // Is there a previous edit, which is not stopped yet?
        this.stopEdit ();

        this.editSteps.addAll (editSteps);
        for (final NotePosition step: this.editSteps)
            this.delayedUpdate (step);
    }


    /** {@inheritDoc} */
    @Override
    public void stopEdit ()
    {
        if (this.editSteps.isEmpty ())
            return;

        for (final NotePosition editStep: this.editSteps)
            this.sendClipData (editStep);
        this.editSteps.clear ();

        this.updateNoteData ();
    }


    private void delayedUpdate (final NotePosition editStep)
    {
        if (this.editSteps.isEmpty ())
            return;
        this.sendClipData (editStep);
        this.host.scheduleTask (() -> this.delayedUpdate (new NotePosition (editStep.getChannel (), editStep.getStep (), editStep.getNote ())), 100);
    }


    /**
     * Update the locally changed step data in Reaper.
     *
     * @param notePosition The position of the note
     */
    private void sendClipData (final NotePosition notePosition)
    {
        final IStepInfo stepInfo = this.data[notePosition.getChannel ()][notePosition.getStep ()][notePosition.getNote ()];
        final double velocity = stepInfo.getVelocity ();
        this.updateStep (notePosition, (int) (velocity * 127), stepInfo.getDuration (), stepInfo.isMuted ());
    }


    /** {@inheritDoc} */
    @Override
    public void clearAll ()
    {
        this.sendOSC ("clear");
    }


    /** {@inheritDoc} */
    @Override
    public void clearStep (final NotePosition notePosition)
    {
        final int channel = notePosition.getChannel ();
        final int step = notePosition.getStep ();
        final int row = notePosition.getNote ();
        this.sendOSC (PATH_NOTE + row + "/clear/" + channel + "/" + this.stepLength, (step + this.editPage * this.numSteps) * this.stepLength);
    }


    /** {@inheritDoc} */
    @Override
    public void moveStepY (final NotePosition notePosition, final int newRow)
    {
        final int channel = notePosition.getChannel ();
        final int step = notePosition.getStep ();
        final int row = notePosition.getNote ();
        this.sendOSC (PATH_NOTE + row + "/moveY/" + channel + "/" + newRow + "/" + this.stepLength, (step + this.editPage * this.numSteps) * this.stepLength);
    }


    /** {@inheritDoc} */
    @Override
    public void clearRow (final int channel, final int row)
    {
        this.sendOSC (PATH_NOTE + row + "/clear/" + channel);
    }


    /** {@inheritDoc} */
    @Override
    public void clearColumn (final int channel, final int column)
    {
        this.sendOSC (PATH_NOTE + "0/clearPosition/" + channel + "/" + this.stepLength, (column + this.editPage * this.numSteps) * this.stepLength);
    }


    /** {@inheritDoc} */
    @Override
    public boolean hasRowData (final int channel, final int row)
    {
        synchronized (this.notes)
        {
            for (int step = 0; step < this.numSteps; step++)
            {
                if (this.data[channel][step][row].getState () != StepState.OFF)
                    return true;
            }
            return false;
        }
    }


    /** {@inheritDoc} */
    @Override
    public boolean hasColumnData (final int channel, final int column)
    {
        synchronized (this.notes)
        {
            for (int row = 0; row < 128; row++)
            {
                if (this.data[channel][column][row].getState () != StepState.OFF)
                    return true;
            }
            return false;
        }
    }


    /** {@inheritDoc} */
    @Override
    public int getLowestRowWithData ()
    {
        int min = 128;
        for (int channel = 0; channel < 16; channel++)
        {
            final int lower = this.getLowestRowWithData (channel);
            if (lower >= 0 && lower < min)
                min = lower;
        }
        return min == 128 ? -1 : min;
    }


    /** {@inheritDoc} */
    @Override
    public int getHighestRowWithData ()
    {
        int max = -1;
        for (int channel = 0; channel < 16; channel++)
        {
            final int upper = this.getHighestRowWithData (channel);
            if (upper >= 0 && upper > max)
                max = upper;
        }
        return max;
    }


    /** {@inheritDoc} */
    @Override
    public int getLowestRowWithData (final int channel)
    {
        for (int row = 0; row < this.numRows; row++)
            if (this.hasRowData (channel, row))
                return row;
        return -1;
    }


    /** {@inheritDoc} */
    @Override
    public int getHighestRowWithData (final int channel)
    {
        for (int row = this.numRows - 1; row >= 0; row--)
            if (this.hasRowData (channel, row))
                return row;
        return -1;
    }


    /** {@inheritDoc} */
    @Override
    public int getHighestRow (final int channel, final int step)
    {
        synchronized (this.notes)
        {
            for (int row = this.numRows - 1; row >= 0; row--)
            {
                if (this.data[channel] != null && this.data[channel][step] != null && this.data[channel][step][row] != null && this.data[channel][step][row].getState () != StepState.OFF)
                    return row;
            }
        }
        return -1;
    }


    /** {@inheritDoc} */
    @Override
    public void setStepLength (final double length)
    {
        this.stepLength = length;
        this.updateNoteData ();
    }


    /** {@inheritDoc} */
    @Override
    public double getStepLength ()
    {
        return this.stepLength;
    }


    /** {@inheritDoc} */
    @Override
    public void scrollToPage (final int page)
    {
        this.editPage = Math.clamp (page, 0, this.maxPage - 1);
        this.updateNoteData ();
    }


    /** {@inheritDoc} */
    @Override
    public int getEditPage ()
    {
        return this.editPage;
    }


    /** {@inheritDoc} */
    @Override
    public void scrollStepsPageBackwards ()
    {
        this.scrollToPage (this.editPage - 1);
    }


    /** {@inheritDoc} */
    @Override
    public void scrollStepsPageForward ()
    {
        this.scrollToPage (this.editPage + 1);
    }


    /** {@inheritDoc} */
    @Override
    public boolean canScrollStepsBackwards ()
    {
        return this.getEditPage () > 0;
    }


    /** {@inheritDoc} */
    @Override
    public boolean canScrollStepsForwards ()
    {
        return this.editPage < this.maxPage - 1;
    }


    /** {@inheritDoc} */
    @Override
    public void duplicate ()
    {
        this.sendOSC ("duplicate");
    }


    /** {@inheritDoc} */
    @Override
    public void duplicateContent ()
    {
        this.sendOSC ("duplicateContent");
    }


    /** {@inheritDoc} */
    @Override
    public void quantize (final double amount)
    {
        this.sender.processDoubleArg (Processor.QUANTIZE, amount);
    }


    /** {@inheritDoc} */
    @Override
    public void transpose (final int semitones)
    {
        this.sendOSC ("transpose", semitones);
    }


    /**
     * Set the play position. If the play cursor is playing a part of the cursor clip.
     *
     * @param playPosition The play position or -1 if the play cursor is not playing a part of the
     *            clip
     */
    public void setPlayPosition (final double playPosition)
    {
        this.playPosition = playPosition;
    }


    /**
     * Set the play start (only stores the value).
     *
     * @param start The play start
     */
    public void setPlayStartIntern (final double start)
    {
        this.clipStart = start;
        this.updateNoteData ();
    }


    /**
     * Set the play end (only stores the value).
     *
     * @param end The play end
     */
    public void setPlayEndIntern (final double end)
    {
        this.clipEnd = end;
        this.updateNoteData ();
    }


    /**
     * Update all notes of the clip.
     *
     * @param notes Notes array
     */
    public void setNotes (final List<Note> notes)
    {
        synchronized (this.notes)
        {
            this.notes.clear ();
            this.notes.addAll (notes);
            this.updateNoteData ();
        }
    }


    private void updateNoteData ()
    {
        synchronized (this.notes)
        {
            // Clear the data array
            for (int channel = 0; channel < 16; channel++)
            {
                for (int row = 0; row < this.numRows; row++)
                {
                    for (int step = 0; step < this.numSteps; step++)
                    {
                        final StepInfoImpl stepInfo = this.data[channel][step][row];
                        if (this.editSteps.isEmpty ())
                            stepInfo.setState (StepState.OFF);
                    }
                }
            }
            this.notes.forEach (this::updateNote);
            this.calcPages ();
        }
    }


    private void updateNote (final Note note)
    {
        // Is the note on the current page window?
        final int row = note.getPitch ();
        if (row < 0 || row >= this.numRows)
            return;

        final int step = (int) Math.floor (note.getStart () / this.stepLength + STEP_EPSILON);
        final int pageOffset = this.editPage * this.numSteps;
        final int relToPage = step - pageOffset;
        if (relToPage < 0 || relToPage >= this.numSteps)
            return;

        final int channel = note.getChannel ();
        final StepInfoImpl stepInfo = this.data[channel][relToPage][row];
        if (!this.editSteps.isEmpty ())
            return;

        stepInfo.setSelected (note.isSelected ());
        stepInfo.setMuted (note.isMuted ());
        stepInfo.setState (StepState.START);
        stepInfo.setDuration (note.getEnd () - note.getStart ());
        stepInfo.setVelocity (note.getVelocity () / 127.0);

        // Extend longer notes
        final int endStep = Math.min ((int) Math.floor (note.getEnd () / this.stepLength + STEP_EPSILON) - pageOffset, this.numSteps);
        for (int i = relToPage + 1; i < endStep; i++)
        {
            final StepInfoImpl stepInfoEx = this.data[channel][i][row];
            stepInfoEx.setState (StepState.CONTINUE);
            stepInfoEx.setSelected (note.isSelected ());
            stepInfoEx.setMuted (note.isMuted ());
        }
    }


    /** {@inheritDoc}} */
    @Override
    protected Processor getProcessor ()
    {
        return Processor.CLIP;
    }


    /** {@inheritDoc}} */
    @Override
    public boolean isPinned ()
    {
        // Not supported
        return false;
    }


    /** {@inheritDoc}} */
    @Override
    public void togglePinned ()
    {
        // Not supported
    }


    /** {@inheritDoc}} */
    @Override
    public void setPinned (final boolean isPinned)
    {
        // Not supported
    }


    /** {@inheritDoc} */
    @Override
    public NotePosition getNextNote (final NotePosition activeNotePosition, final boolean ignoreChannel)
    {
        final NotePosition pos = activeNotePosition == null ? new NotePosition (0, 0, 128) : activeNotePosition;
        final int channel = pos.getChannel ();
        final int channelStart = ignoreChannel ? 0 : channel;
        final int channelEnd = ignoreChannel ? 16 : channel + 1;

        for (int step = pos.getStep (); step < this.numSteps; step++)
        {
            final int startNote = step == pos.getStep () ? pos.getNote () - 1 : 127;
            for (int row = startNote; row >= 0; row--)
            {
                for (int chn = channelStart; chn < channelEnd; chn++)
                {
                    if (this.data[chn] != null && this.data[chn][step] != null && this.data[chn][step][row] != null && this.data[chn][step][row].getState () == StepState.START)
                        return new NotePosition (chn, step, row);
                }
            }
        }
        return null;
    }


    /** {@inheritDoc} */
    @Override
    public NotePosition getPreviousNote (final NotePosition activeNotePosition, final boolean ignoreChannel)
    {
        final NotePosition pos = activeNotePosition == null ? new NotePosition (0, this.numSteps - 1, -1) : activeNotePosition;
        final int channel = pos.getChannel ();
        final int channelStart = ignoreChannel ? 0 : channel;
        final int channelEnd = ignoreChannel ? 16 : channel + 1;

        for (int step = pos.getStep (); step >= 0; step--)
        {
            final int startNote = step == pos.getStep () ? pos.getNote () + 1 : 0;
            for (int row = startNote; row < 128; row++)
            {
                for (int chn = channelStart; chn < channelEnd; chn++)
                {
                    if (this.data[chn] != null && this.data[chn][step] != null && this.data[chn][step][row] != null && this.data[chn][step][row].getState () == StepState.START)
                        return new NotePosition (chn, step, row);
                }
            }
        }
        return null;
    }
}