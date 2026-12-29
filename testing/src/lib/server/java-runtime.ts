import { serverJavaVersion } from "../product";

export const PANEL_JAVA_VERSION = serverJavaVersion();

export function panelHostJava(serverJava: number): number {
  return Math.max(serverJava, PANEL_JAVA_VERSION);
}

export const JAVA_FEATURE_VERSION = /^\d{1,2}$/;

export const NEWEST_TESTED_JAVA = 27;

export function temurinJre(featureVersion: number): string {
  return `eclipse-temurin:${featureVersion}-jre`;
}

export function temurinJdk(featureVersion: number): string {
  return `eclipse-temurin:${featureVersion}-jdk`;
}
