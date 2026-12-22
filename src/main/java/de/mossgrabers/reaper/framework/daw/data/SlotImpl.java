// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.framework.daw.data;

import de.mossgrabers.framework.controller.color.ColorEx;
import de.mossgrabers.framework.daw.ITransport;
import de.mossgrabers.framework.daw.data.IScene;
import de.mossgrabers.framework.daw.data.ISlot;
import de.mossgrabers.framework.daw.data.ITrack;
import de.mossgrabers.framework.daw.data.bank.ISceneBank;
import de.mossgrabers.reaper.communication.Processor;
import de.mossgrabers.reaper.framework.daw.DataSetupEx;


/**
 * Encapsulates the data of a slot.
 *
 * @author Jürgen Moßgraber
 */
public class SlotImpl extends ItemImpl implements ISlot
{
    private final ITrack     track;
    private boolean          hasContent;
    private boolean          isMuted;
    private ColorEx          color = new ColorEx (0.2, 0.2, 0.2);
    private final ISceneBank sceneBank;
    private double           startTime;
    private double           endTime;


    /**
     * Constructor.
     *
     * @param dataSetup Some configuration variables
     * @param track The track
     * @param index The index of the slot
     * @param sceneBank The scene bank
     */
    public SlotImpl (final DataSetupEx dataSetup, final ITrack track, final int index, final ISceneBank sceneBank)
    {
        super (dataSetup, index);

        this.track = track;
        this.sceneBank = sceneBank;
    }


    /** {@inheritDoc} */
    @Override
    public boolean hasContent ()
    {
        return this.hasContent;
    }


    /**
     * Set the 'has content' state.
     *
     * @param hasContent True if the slot has content
     */
    public void setHasContent (final boolean hasContent)
    {
        this.hasContent = hasContent;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isMuted ()
    {
        return this.isMuted;
    }


    /**
     * Set the clip muted.
     *
     * @param isMuted True if muted
     */
    public void setMuted (final boolean isMuted)
    {
        this.isMuted = isMuted;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isRecordingQueued ()
    {
        return false;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isRecording ()
    {
        if (!this.doesExist ())
            return false;

        final ITransport transport = this.dataSetup.getTransport ();
        if (!transport.isRecording () || !this.track.isRecArm ())
            return false;

        // Play cursor is in range of the clip
        final double playPosition = transport.getPosition ();
        if (this.hasContent ())
            return this.isInRange (playPosition);

        // An empty slot has no position, therefore use the range of the scene
        final IScene scene = this.sceneBank.getItem (this.index);
        return scene.doesExist () && scene instanceof final SceneImpl sceneImpl && playPosition >= sceneImpl.getBeginPosition () && playPosition <= sceneImpl.getEndPosition ();
    }


    /** {@inheritDoc} */
    @Override
    public boolean isPlayingQueued ()
    {
        return false;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isPlaying ()
    {
        if (!this.doesExist () || !this.hasContent ())
            return false;

        // Play cursor is in range of the clip and playback is active
        final ITransport transport = this.dataSetup.getTransport ();
        return transport.isPlaying () && this.isInRange (transport.getPosition ());
    }


    /**
     * Set the position of the clip in the arranger.
     *
     * @param startTime The start of the clip in seconds
     * @param endTime The end of the clip in seconds
     */
    public void setTimeRange (final double startTime, final double endTime)
    {
        this.startTime = startTime;
        this.endTime = endTime;
    }


    private boolean isInRange (final double time)
    {
        // Exclude the end, otherwise 2 adjacent clips would be active at the same time
        return time >= this.startTime && time < this.endTime;
    }


    /** {@inheritDoc} */
    @Override
    public boolean isStopQueued ()
    {
        return false;
    }


    /** {@inheritDoc} */
    @Override
    public ColorEx getColor ()
    {
        return this.color;
    }


    /** {@inheritDoc} */
    @Override
    public void setColor (final ColorEx color)
    {
        this.color = color;
    }


    /** {@inheritDoc} */
    @Override
    public void select ()
    {
        if (this.getIndex () >= 0)
            this.sendTrackClipOSC ("select");
    }


    /** {@inheritDoc} */
    @Override
    public void launch (final boolean isPressed, final boolean isAlternative)
    {
        // There is no alternative launch
        if (isPressed && this.getIndex () >= 0)
            this.sendTrackClipOSC ("launch");
    }


    /** {@inheritDoc} */
    @Override
    public void startRecording ()
    {
        if (this.getIndex () >= 0)
            this.sendTrackClipOSC ("record");
    }


    /** {@inheritDoc} */
    @Override
    public void remove ()
    {
        if (this.getIndex () >= 0)
            this.sendTrackClipOSC ("remove");
    }


    /** {@inheritDoc} */
    @Override
    public void duplicate ()
    {
        if (this.getIndex () >= 0)
            this.sendTrackClipOSC ("duplicate");
    }


    /** {@inheritDoc} */
    @Override
    public void paste (final ISlot slot)
    {
        slot.duplicate ();
    }


    /** {@inheritDoc} */
    @Override
    public void insertFile (final String path)
    {
        if (this.getIndex () >= 0)
            this.sendTrackClipOSC ("insertFile", path);
    }


    private void sendTrackClipOSC (final String command)
    {
        this.sendOSC (this.track.getPosition () + "/clip/" + this.getPosition () + "/" + command);
    }


    private void sendTrackClipOSC (final String command, final String value)
    {
        this.sendOSC (this.track.getPosition () + "/clip/" + this.getPosition () + "/" + command, value);
    }


    /** {@inheritDoc} */
    @Override
    protected Processor getProcessor ()
    {
        return Processor.TRACK;
    }
}
