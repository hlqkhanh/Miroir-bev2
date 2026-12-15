package com.miroir.application.reporting.command;

import java.util.*;

/** Typed application input; null means no supplied value. */
public record ActivitySimulationCommand(Double targetMau, Double targetViews) {}
