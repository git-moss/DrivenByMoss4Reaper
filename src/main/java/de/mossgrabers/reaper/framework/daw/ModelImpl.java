// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.framework.daw;

import de.mossgrabers.framework.configuration.Configuration;
import de.mossgrabers.framework.controller.color.ColorEx;
import de.mossgrabers.framework.daw.AbstractModel;
import de.mossgrabers.framework.daw.ModelSetup;
import de.mossgrabers.framework.daw.clip.INoteClip;
import de.mossgrabers.framework.daw.constants.DeviceID;
import de.mossgrabers.framework.daw.data.IDrumDevice;
import de.mossgrabers.framework.daw.data.ISlot;
import de.mossgrabers.framework.daw.data.ISpecificDevice;
import de.mossgrabers.framework.daw.data.ITrack;
import de.mossgrabers.framework.daw.data.bank.ISceneBank;
import de.mossgrabers.framework.daw.data.bank.ISlotBank;
import de.mossgrabers.framework.parameter.IFocusedParameter;
import de.mossgrabers.framework.scale.Scales;
import de.mossgrabers.framework.utils.FrameworkException;
import de.mossgrabers.reaper.communication.Processor;
import de.mossgrabers.reaper.framework.IniFiles;
import de.mossgrabers.reaper.framework.daw.data.CursorDeviceImpl;
import de.mossgrabers.reaper.framework.daw.data.CursorLayerImpl;
import de.mossgrabers.reaper.framework.daw.data.CursorTrackImpl;
import de.mossgrabers.reaper.framework.daw.data.DrumDeviceImpl;
import de.mossgrabers.reaper.framework.daw.data.EqualizerDeviceImpl;
import de.mossgrabers.reaper.framework.daw.data.MasterTrackImpl;
import de.mossgrabers.reaper.framework.daw.data.SlotImpl;
import de.mossgrabers.reaper.framework.daw.data.TrackImpl;
import de.mossgrabers.reaper.framework.daw.data.bank.MarkerBankImpl;
import de.mossgrabers.reaper.framework.daw.data.bank.ResizedSlotBank;
import de.mossgrabers.reaper.framework.daw.data.bank.SceneBankImpl;
import de.mossgrabers.reaper.framework.daw.data.bank.SlotBankImpl;
import de.mossgrabers.reaper.framework.daw.data.bank.TrackBankImpl;
import de.mossgrabers.reaper.framework.daw.data.parameter.FocusedParameterImpl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;


/**
 * The model which contains all data and access to the DAW.
 *
 * @author Jürgen Moßgraber
 */
public class ModelImpl extends AbstractModel
{
    private final DataSetupEx                 dataSetup;
    private final Map<Integer, SceneBankImpl> sceneBanks = HashMap.newHashMap (1);
    private final Map<Integer, ISlotBank>     slotBanks  = HashMap.newHashMap (1);
    private final FocusedParameterImpl        focusedParameter;


    /**
     * Constructor.
     *
     * @param configuration The configuration
     * @param modelSetup The configuration parameters for the model
     * @param dataSetup Some setup variables
     * @param scales The scales object
     * @param iniFiles The INI configuration files
     */
    public ModelImpl (final Configuration configuration, final ModelSetup modelSetup, final DataSetupEx dataSetup, final Scales scales, final IniFiles iniFiles)
    {
        super (modelSetup, dataSetup, scales);

        this.dataSetup = dataSetup;

        final int numParams = modelSetup.getNumParams ();
        final int numListParams = modelSetup.getNumListParams ();
        final int numTracks = modelSetup.getNumTracks ();
        final int numSends = modelSetup.getNumSends ();
        final int numScenes = modelSetup.getNumScenes ();
        final int numDevicesInBank = modelSetup.getNumDevicesInBank ();
        final int numDeviceLayers = modelSetup.getNumDeviceLayers ();
        final int numDrumPadLayers = modelSetup.getNumDrumPadLayers ();

        this.application = new ApplicationImpl (dataSetup);
        this.arranger = new ArrangerImpl (dataSetup);
        this.mixer = new MixerImpl (dataSetup);
        this.project = new ProjectImpl (dataSetup, this, configuration, numParams);
        this.transport = new TransportImpl (dataSetup, this);
        this.groove = new GrooveImpl (dataSetup);
        this.markerBank = new MarkerBankImpl (dataSetup, modelSetup.getNumMarkers ());
        this.cursorTrack = new CursorTrackImpl (this, numParams, numSends, numScenes);

        dataSetup.setCursorTrack ((CursorTrackImpl) this.cursorTrack);
        dataSetup.setTransport (this.transport);

        if (modelSetup.wantsClipLauncherNavigator ())
            this.clipLauncherNavigator = new ClipLauncherNavigatorImpl (this);

        // ----------------------------------------------------------------
        // Create devices

        // Cursor device
        this.cursorDevice = new CursorDeviceImpl (dataSetup, numSends, numParams, numListParams, numDevicesInBank, numDeviceLayers, numDrumPadLayers);
        this.focusedParameter = new FocusedParameterImpl ((CursorDeviceImpl) this.cursorDevice);

        // Drum Machine
        final List<IDrumDevice> drumDevices = new ArrayList<> ();
        if (modelSetup.wantsMainDrumDevice ())
        {
            this.drumDevice = new DrumDeviceImpl (dataSetup, numSends, numParams, numDevicesInBank, numDeviceLayers, numDrumPadLayers);
            drumDevices.add (this.drumDevice);

            // Additional drum machines with different drum pad page sizes
            final int [] additionalDrumDevicePageSizes = modelSetup.wantsAdditionalDrumDevices ();
            for (final int pageSize: additionalDrumDevicePageSizes)
            {
                final DrumDeviceImpl addDrumDevice = new DrumDeviceImpl (dataSetup, numSends, 0, 0, pageSize, pageSize);
                this.additionalDrumDevices.put (Integer.valueOf (pageSize), addDrumDevice);
            }
            drumDevices.addAll (this.additionalDrumDevices.values ());
        }

        // Assign an empty dummy implementation since there are no device layers in Reaper
        this.cursorLayer = new CursorLayerImpl (numDevicesInBank, numDeviceLayers);

        ISpecificDevice firstInstrumentDevice = null;
        for (final DeviceID deviceID: modelSetup.getDeviceIDs ())
        {
            switch (deviceID)
            {
                case FIRST_INSTRUMENT, NI_KOMPLETE:
                    if (firstInstrumentDevice == null)
                    {
                        firstInstrumentDevice = new CursorDeviceImpl (dataSetup, Processor.PRIMARY, numSends, numParams, 0, numDevicesInBank, numDeviceLayers, numDrumPadLayers);
                        this.specificDevices.put (DeviceID.FIRST_INSTRUMENT, firstInstrumentDevice);
                    }
                    if (deviceID == DeviceID.NI_KOMPLETE)
                        this.specificDevices.put (deviceID, new KompleteDevice (firstInstrumentDevice));
                    break;

                case EQ:
                    this.specificDevices.put (deviceID, new EqualizerDeviceImpl (dataSetup, numParams));
                    break;

                default:
                    // Not used
                    break;
            }
        }

        // ----------------------------------------------------------------
        // Create track banks

        final ISceneBank sceneBank = this.getSceneBank (numScenes);
        this.trackBank = new TrackBankImpl (dataSetup, (ApplicationImpl) this.application, drumDevices, numTracks, sceneBank, numScenes, numSends, numParams, modelSetup.hasFlatTrackList (), modelSetup.hasFullFlatTrackList ());
        this.masterTrack = new MasterTrackImpl (dataSetup, (TrackBankImpl) this.trackBank, numSends, numParams);
        ((TrackBankImpl) this.trackBank).setMasterTrack ((TrackImpl) this.masterTrack);
        this.effectTrackBank = null;

        final int numResults = modelSetup.getNumResults ();
        if (numResults > 0)
            this.browser = new BrowserImpl (dataSetup, this.cursorDevice, modelSetup.getNumFilterColumnEntries (), numResults);

        this.currentTrackBank = this.trackBank;
    }


    /** {@inheritDoc} */
    @Override
    public ISceneBank getSceneBank (final int numScenes)
    {
        return this.sceneBanks.computeIfAbsent (Integer.valueOf (numScenes), key -> new SceneBankImpl (this.dataSetup, numScenes));
    }


    /** {@inheritDoc} */
    @Override
    public ISlotBank getSlotBank (final int numSlots)
    {
        return this.slotBanks.computeIfAbsent (Integer.valueOf (numSlots), key -> new ResizedSlotBank (this.cursorTrack, numSlots));
    }


    /** {@inheritDoc} */
    @Override
    public INoteClip getNoteClip (final int cols, final int rows)
    {
        synchronized (this.cursorClips)
        {
            return this.cursorClips.computeIfAbsent (cols + "-" + rows, k -> new CursorClipImpl (this.dataSetup, cols, rows));
        }
    }


    /** {@inheritDoc} */
    @Override
    public void createNoteClip (final ITrack track, final ISlot slot, final int lengthInBeats, final boolean overdub)
    {
        // The new clip is already selected by the backend
        if (overdub)
        {
            final TrackImpl trackImpl = getTrackImpl (track);
            if (trackImpl != null)
                trackImpl.createClipAndRecord (lengthInBeats);
        }
        else
            track.createClip (slot.getIndex (), lengthInBeats);
    }


    /** {@inheritDoc} */
    @Override
    public void recordNoteClip (final ITrack track, final ISlot slot)
    {
        final TrackImpl trackImpl = getTrackImpl (track);
        if (trackImpl != null)
            trackImpl.recordClip ();
    }


    /**
     * Get the track implementation. The cursor track is resolved to the pinned or selected track.
     *
     * @param track The track
     * @return The track implementation or null if there is none (e.g. no track is selected)
     */
    private static TrackImpl getTrackImpl (final ITrack track)
    {
        final ITrack resolvedTrack = track instanceof final CursorTrackImpl cursorTrack ? cursorTrack.getPinnedOrSelectedTrack () : track;
        return resolvedTrack instanceof final TrackImpl trackImpl ? trackImpl : null;
    }


    /** {@inheritDoc} */
    @Override
    public INoteClip getCursorClip ()
    {
        if (this.cursorClips.isEmpty ())
            throw new FrameworkException ("No cursor clip created!");
        return this.cursorClips.values ().iterator ().next ();
    }


    /** {@inheritDoc} */
    @Override
    public void ensureClip ()
    {
        this.getNoteClip (0, 0);
    }


    /** {@inheritDoc} */
    @Override
    public boolean isCursorDeviceOnMasterTrack ()
    {
        return this.getMasterTrack ().isSelected ();
    }


    /** {@inheritDoc} */
    @Override
    public boolean canConvertClip ()
    {
        return true;
    }


    /** {@inheritDoc} */
    @Override
    public void cleanup ()
    {
        if (this.clipLauncherNavigator != null)
            ((ClipLauncherNavigatorImpl) this.clipLauncherNavigator).shutdown ();
    }


    /** {@inheritDoc} */
    @Override
    public Optional<IFocusedParameter> getFocusedParameter ()
    {
        return Optional.of (this.focusedParameter);
    }


    /**
     * Store all notes of the cursor clip.
     *
     * @param notes The notes to store
     */
    public void setCursorClipNotes (final List<Note> notes)
    {
        synchronized (this.cursorClips)
        {
            for (final INoteClip clip: this.cursorClips.values ())
                ((CursorClipImpl) clip).setNotes (notes);
        }
    }


    /**
     * Set the exists state for all cursor clip objects.
     *
     * @param exists The exists state
     */
    public void setCursorClipExists (final boolean exists)
    {
        synchronized (this.cursorClips)
        {
            for (final INoteClip clip: this.cursorClips.values ())
                ((CursorClipImpl) clip).setExistsValue (exists);
        }
    }


    /**
     * Set the play start for all cursor clip objects.
     *
     * @param start The start
     */
    public void setCursorClipPlayStart (final double start)
    {
        synchronized (this.cursorClips)
        {
            for (final INoteClip clip: this.cursorClips.values ())
                ((CursorClipImpl) clip).setPlayStartIntern (start);
        }
    }


    /**
     * Set the play end for all cursor clip objects.
     *
     * @param end The end
     */
    public void setCursorClipPlayEnd (final double end)
    {
        synchronized (this.cursorClips)
        {
            for (final INoteClip clip: this.cursorClips.values ())
                ((CursorClipImpl) clip).setPlayEndIntern (end);
        }
    }


    /**
     * Set the play position for all cursor clip objects.
     *
     * @param playPosition The play position
     */
    public void setCursorClipPlayPosition (final double playPosition)
    {
        synchronized (this.cursorClips)
        {
            for (final INoteClip clip: this.cursorClips.values ())
                ((CursorClipImpl) clip).setPlayPosition (playPosition);
        }
    }


    /**
     * Set clip color value.
     *
     * @param color Array with 3 elements: red, green, blue (0..1)
     */
    public void setCursorClipColorValue (final double [] color)
    {
        synchronized (this.cursorClips)
        {
            for (final INoteClip clip: this.cursorClips.values ())
                ((CursorClipImpl) clip).setColorValue (color);
        }
    }


    /**
     * Set clip loop source value.
     *
     * @param isLoopEnabled True if loop source is enabled
     */
    public void setCursorClipLoopIsEnabled (final boolean isLoopEnabled)
    {
        synchronized (this.cursorClips)
        {
            for (final INoteClip clip: this.cursorClips.values ())
                ((CursorClipImpl) clip).setLoopEnabledState (isLoopEnabled);
        }
    }


    /**
     * Set all clips.
     *
     * @param clipsStr The encoded clips formatted like
     *            "trackindex1:clipindex1:name1:position1:color1;..."
     */
    public void setClips (final String clipsStr)
    {
        if (clipsStr == null)
            return;

        final String [] clipParts = clipsStr.trim ().split (";");
        int pos = 0;
        int maxSlotCount = 0;
        final TrackBankImpl tb = (TrackBankImpl) this.trackBank;
        while (pos < clipParts.length)
        {
            final int trackIndex = Integer.parseInt (clipParts[pos++]);
            final TrackImpl track = tb.getUnpagedItem (trackIndex);
            final SlotBankImpl slotBank = (SlotBankImpl) track.getSlotBank ();

            final int numClips = Integer.parseInt (clipParts[pos++]);
            if (numClips > maxSlotCount)
                maxSlotCount = numClips;
            slotBank.setItemCount (numClips);

            for (int i = 0; i < numClips; i++)
            {
                final String name = clipParts[pos++];
                final boolean isSelected = Integer.parseInt (clipParts[pos++]) > 0;
                final Optional<double []> color = this.parseColor (clipParts[pos++]);
                final boolean isMuted = Integer.parseInt (clipParts[pos++]) > 0;
                final double startTime = Double.parseDouble (clipParts[pos++]);
                final double endTime = Double.parseDouble (clipParts[pos++]);

                final SlotImpl slot = slotBank.getUnpagedItem (i);
                slot.setPosition (i);
                slot.setSelected (isSelected);
                slot.setMuted (isMuted);
                slot.setTimeRange (startTime, endTime);
                slot.setInternalName (name);
                if (color.isPresent ())
                    slot.setColor (new ColorEx (color.get ()));
                slot.setExists (true);
                slot.setHasContent (true);
            }
        }

        // Set all scene banks to the same size
        final int size = tb.getUnpagedItemCount ();
        for (int i = 0; i < size; i++)
        {
            final TrackImpl track = tb.getUnpagedItem (i);
            final SlotBankImpl slotBank = (SlotBankImpl) track.getSlotBank ();

            final int itemCount = slotBank.getItemCount ();
            slotBank.setMaxSlotCount (maxSlotCount);

            for (int slotIndex = itemCount; slotIndex < maxSlotCount; slotIndex++)
            {
                final SlotImpl slot = slotBank.getUnpagedItem (slotIndex);
                slot.setPosition (slotIndex);
                slot.setExists (true);
                slot.setHasContent (false);
            }
        }
    }


    /**
     * Parse three double values separated by a space character.
     *
     * @param value The string to parse
     * @return The three double values
     */
    public Optional<double []> parseColor (final String value)
    {
        final String [] values = value.split (" ");
        if (values.length != 3)
        {
            this.host.error ("Color: Wrong number of arguments: " + values.length);
            final StringBuilder str = new StringBuilder ();
            for (final String value2: values)
                str.append (value2).append (':');
            this.host.error (str.toString ());
            return Optional.empty ();
        }
        final double d1 = Double.parseDouble (values[0]);
        if (d1 < 0)
            return Optional.empty ();
        return Optional.of (new double []
        {
            d1 / 255.0,
            Double.parseDouble (values[1]) / 255.0,
            Double.parseDouble (values[2]) / 255.0
        });
    }


    /**
     * Get all scene banks.
     *
     * @return The scene banks
     */
    public Collection<SceneBankImpl> getSceneBanks ()
    {
        return this.sceneBanks.values ();
    }
}