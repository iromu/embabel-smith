/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

package org.iromu.embabel.smith.builder.publish;

// For git, the location names the repository and in-repo path, never the temporary clone
// that close() deletes.
public record PublishResult(String location, boolean pushed) {
}
