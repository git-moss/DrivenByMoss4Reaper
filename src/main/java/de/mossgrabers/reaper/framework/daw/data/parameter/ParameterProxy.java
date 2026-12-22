package de.mossgrabers.reaper.framework.daw.data.parameter;

import de.mossgrabers.framework.controller.valuechanger.IValueChanger;
import de.mossgrabers.framework.observer.IValueObserver;
import de.mossgrabers.framework.parameter.IParameter;
import de.mossgrabers.reaper.framework.daw.data.bank.ParameterBankImpl;


/**
 * Allows to store specific parameters from a parameter bank (e.g. for parameter binding) but can
 * internally be replaced.
 *
 * @author Jürgen Moßgraber
 */
public class ParameterProxy implements IParameterEx
{
    private final ParameterBankImpl bank;
    private final int               index;


    /**
     * Constructor.
     *
     * @param bank The parameter bank
     * @param index The index of the parameter in the bank to proxy
     */
    public ParameterProxy (final ParameterBankImpl bank, final int index)
    {
        this.bank = bank;
        this.index = index;
    }


    /** {@inheritDoc} */
    @Override
    public boolean doesExist ()
    {
        return this.getParam ().doesExist ();
    }


    /** {@inheritDoc} */
    @Override
    public int getIndex ()
    {
        return this.getParam ().getIndex ();
    }


    /** {@inheritDoc} */
    @Override
    public int getPosition ()
    {
        return this.getParam ().getPosition ();
    }


    /** {@inheritDoc} */
    @Override
    public boolean isSelected ()
    {
        return this.getParam ().isSelected ();
    }


    /** {@inheritDoc} */
    @Override
    public void setSelected (final boolean isSelected)
    {
        this.getParam ().setSelected (isSelected);
    }


    /** {@inheritDoc} */
    @Override
    public void select ()
    {
        this.getParam ().select ();
    }


    /** {@inheritDoc} */
    @Override
    public void toggleMultiSelect ()
    {
        this.getParam ().toggleMultiSelect ();
    }


    /** {@inheritDoc} */
    @Override
    public String getName ()
    {
        return this.getParam ().getName ();
    }


    /** {@inheritDoc} */
    @Override
    public String getName (final int limit)
    {
        return this.getParam ().getName (limit);
    }


    /** {@inheritDoc} */
    @Override
    public void addNameObserver (final IValueObserver<String> observer)
    {
        this.getParam ().addNameObserver (observer);
    }


    /** {@inheritDoc} */
    @Override
    public void setName (final String name)
    {
        this.getParam ().setName (name);
    }


    /** {@inheritDoc} */
    @Override
    public void enableObservers (final boolean enable)
    {
        this.getParam ().enableObservers (enable);
    }


    /** {@inheritDoc} */
    @Override
    public void inc (final double increment)
    {
        this.getParam ().inc (increment);
    }


    /** {@inheritDoc} */
    @Override
    public String getDisplayedValue ()
    {
        return this.getParam ().getDisplayedValue ();
    }


    /** {@inheritDoc} */
    @Override
    public String getDisplayedValue (final int limit)
    {
        return this.getParam ().getDisplayedValue (limit);
    }


    /** {@inheritDoc} */
    @Override
    public int getValue ()
    {
        return this.getParam ().getValue ();
    }


    /** {@inheritDoc} */
    @Override
    public void setValue (final int value)
    {
        this.getParam ().setValue (value);
    }


    /** {@inheritDoc} */
    @Override
    public void setValue (final IValueChanger valueChanger, final int value)
    {
        this.getParam ().setValue (valueChanger, value);
    }


    /** {@inheritDoc} */
    @Override
    public void setNormalizedValue (final double value)
    {
        this.getParam ().setNormalizedValue (value);
    }


    /** {@inheritDoc} */
    @Override
    public void setValueImmediatly (final int value)
    {
        this.getParam ().setValueImmediatly (value);
    }


    /** {@inheritDoc} */
    @Override
    public void changeValue (final int value)
    {
        this.getParam ().changeValue (value);
    }


    /** {@inheritDoc} */
    @Override
    public void changeValue (final IValueChanger valueChanger, final int value)
    {
        this.getParam ().changeValue (valueChanger, value);
    }


    /** {@inheritDoc} */
    @Override
    public void resetValue ()
    {
        this.getParam ().resetValue ();
    }


    /** {@inheritDoc} */
    @Override
    public void touchValue (final boolean isBeingTouched)
    {
        this.getParam ().touchValue (isBeingTouched);
    }


    /** {@inheritDoc} */
    @Override
    public int getModulatedValue ()
    {
        return this.getParam ().getModulatedValue ();
    }


    /** {@inheritDoc} */
    @Override
    public void setIndication (final boolean enable)
    {
        this.getParam ().setIndication (enable);
    }


    /** {@inheritDoc} */
    @Override
    public double getInternalValue ()
    {
        return this.getParam () instanceof final IParameterEx paramEx ? paramEx.getInternalValue () : 0;
    }


    /** {@inheritDoc} */
    @Override
    public void setInternalValue (final double value)
    {
        if (this.getParam () instanceof final IParameterEx paramEx)
            paramEx.setInternalValue (value);
    }


    /** {@inheritDoc} */
    @Override
    public void setValueStr (final String value)
    {
        if (this.getParam () instanceof final IParameterEx paramEx)
            paramEx.setValueStr (value);
    }


    /** {@inheritDoc} */
    @Override
    public void setInternalName (final String name)
    {
        if (this.getParam () instanceof final IParameterEx paramEx)
            paramEx.setInternalName (name);
    }


    /** {@inheritDoc} */
    @Override
    public void setPosition (final int position)
    {
        if (this.getParam () instanceof final IParameterEx paramEx)
            paramEx.setPosition (position);
    }


    /** {@inheritDoc} */
    @Override
    public void setExists (final boolean exists)
    {
        if (this.getParam () instanceof final IParameterEx paramEx)
            paramEx.setExists (exists);
    }


    private IParameter getParam ()
    {
        return this.bank.getParameter (this.index);
    }


    /** {@inheritDoc} */
    @Override
    public int getNumberOfSteps ()
    {
        return this.getParam ().getNumberOfSteps ();
    }


    /** {@inheritDoc} */
    @Override
    public void setInternalModulatedValue (final double modulatedValue)
    {
        if (this.getParam () instanceof final IParameterEx paramEx)
            paramEx.setInternalModulatedValue (modulatedValue);
    }


    /** {@inheritDoc} */
    @Override
    public void setInternalNumberOfSteps (final int numberOfSteps)
    {
        if (this.getParam () instanceof final IParameterEx paramEx)
            paramEx.setInternalNumberOfSteps (numberOfSteps);
    }
}
