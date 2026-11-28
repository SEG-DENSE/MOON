package org.clyze.doop.ptatoolkit.pta.basic;

import java.util.Collection;
import java.util.Map;

/**
 * The abstraction of method.
 */
public abstract class Method extends AttributeElement {

	private final Map<Integer, Variable> params;
	private final Collection<Variable> retVars;
	private final boolean isPrivate;
	private final boolean isImplicitReachable;

	protected Method(Map<Integer, Variable> params,
					 Collection<Variable> retVars,
					 boolean isPrivate,
					 boolean isImplicitReachable) {
		this.params = params;
		this.retVars = retVars;
		this.isPrivate = isPrivate;
		this.isImplicitReachable = isImplicitReachable;
	}


	public Variable getParameter(int index) {
		return params.get(index);
	}

	public Collection<Variable> getParameters() {
		return params.values();
	}

	/**
	 *
	 * @return all parameters. For instance methods, this variable
	 * will also be returned.
	 */
	public abstract Collection<Variable> getAllParameters();

	public Collection<Variable> getRetVars() {
		return retVars;
	}

	public abstract boolean isInstance();

	public boolean isStatic() {
		return !isInstance();
	}

	public boolean isPrivate() { return isPrivate; }

	public boolean isImplicitReachable() { return isImplicitReachable; }
}
