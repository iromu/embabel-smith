/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.poc.hitl;

/**
 * The class-typed stand-in for the POC's output type, used only by the serialization
 * control: the standard form path (WaitFor.formSubmission → FormBindingRequest) needs a
 * Class at every seam, which is exactly the wall the dynamic awaitable bridges.
 *
 * @author Ivan Rodriguez
 */
public record SetpointForm(String targetTemperature, String mode) {
}
