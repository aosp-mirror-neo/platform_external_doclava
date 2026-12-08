/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.doclava;

import static com.google.doclava.DoclavaRunner.findJavaFiles;
import static com.google.doclava.DoclavaRunner.runWithDocs;
import static com.google.doclava.DoclavaRunner.writeFile;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

/**
 * End-to-end and unit tests verifying {@code -metalavaApiSince} API level extraction and HTML
 * rendering across packages, classes, members, and navigation trees.
 */
@RunWith(JUnit4.class)
public final class MetalavaApiSinceTest {

  @Rule public final TemporaryFolder tempFolder = new TemporaryFolder();

  @Test
  public void commentSinceGetters_initializeLazilyBeforeTagsAreRead() {
    Comment apiSinceComment =
        new Comment("Summary.\n@apiSince 17", null, SourcePositionInfo.UNKNOWN);
    assertEquals("17", apiSinceComment.getApiSince());

    Comment sdkExtComment =
        new Comment(
            "Summary.\n@apiSince 35\n@sdkExtSince R Extensions 4",
            null,
            SourcePositionInfo.UNKNOWN);
    assertEquals("R Extensions 4", sdkExtComment.getSdkExtSince());
    assertEquals("35", sdkExtComment.getApiSince());

    Comment deprecatedComment =
        new Comment(
            "Summary.\n@deprecated Use replacement.\n@deprecatedSince 34",
            null,
            SourcePositionInfo.UNKNOWN);
    assertEquals("34", deprecatedComment.getDeprecatedSince());
    assertTrue(deprecatedComment.isDeprecated());

    Comment hiddenComment =
        new Comment("Internal.\n@hide\n@apiSince 21", null, SourcePositionInfo.UNKNOWN);
    assertEquals("21", hiddenComment.getApiSince());
    assertTrue(hiddenComment.isHidden());
  }

  @Test
  public void metalavaApiSince_rendersApiLevelsEvenWhenTrailingPackageLacksApiSince()
      throws Exception {
    Path srcRoot = tempFolder.newFolder("metalava_since_src").toPath();
    writeFile(
        srcRoot.resolve("test/alpha/package-info.java"),
        """
        /**
         * Alpha package docs.
         * @apiSince 17
         */
        package test.alpha;
        """);
    writeFile(
        srcRoot.resolve("test/alpha/PublicApi.java"),
        """
        package test.alpha;
        /**
         * Public API class.
         * @apiSince 17
         */
        public class PublicApi {
          /**
           * Base constant.
           * @apiSince 17
           */
          public static final int BASE_CONSTANT = 1;

          /**
           * Extension constant.
           * @apiSince 35
           * @sdkExtSince R Extensions 4
           */
          public static final int EXT_CONSTANT = 2;

          /**
           * Creates an instance.
           * @apiSince 17
           */
          public PublicApi() {}

          /**
           * Added in a minor SDK release.
           * @apiSince 36.1
           */
          public void minorVersionMethod() {}

          /**
           * Deprecated method.
           * @deprecated Use {@link #minorVersionMethod()} instead.
           * @apiSince 21
           * @deprecatedSince 34
           */
          @Deprecated
          public void deprecatedMethod() {}
        }
        """);
    // Trailing package (alphabetically after test.alpha) without @apiSince verifies
    // makePackageHDF() latches reference.apilevels="1" rather than overwriting it with "0".
    writeFile(
        srcRoot.resolve("test/zeta/package-info.java"),
        """
        /**
         * Trailing unversioned package docs.
         */
        package test.zeta;
        """);
    writeFile(
        srcRoot.resolve("test/zeta/TrailingClass.java"),
        """
        package test.zeta;
        /** Trailing class without @apiSince. */
        public class TrailingClass {
          public TrailingClass() {}
        }
        """);

    Path docsDir = tempFolder.newFolder("metalava_since_docs").toPath();
    List<String> args = new ArrayList<>();
    args.addAll(
        Arrays.asList(
            "-sourcepath",
            srcRoot.toString(),
            "-metalavaApiSince",
            "-devsite",
            "-yamlV2",
            "-toroot",
            "/",
            "-hdf",
            "dac",
            "true"));
    args.addAll(findJavaFiles(srcRoot));
    runWithDocs(docsDir, args);

    String packagesHtml = Files.readString(docsDir.resolve("reference/packages.html"), UTF_8);
    assertTrue(
        "Expected data-version-added=\"17\" in packages.html:\n" + packagesHtml,
        packagesHtml.contains("data-version-added=\"17\""));

    String packageSummaryHtml =
        Files.readString(docsDir.resolve("reference/test/alpha/package-summary.html"), UTF_8);
    assertTrue(
        "Expected Added in API level 17 in package-summary.html:\n" + packageSummaryHtml,
        packageSummaryHtml.contains(
            "Added in <a href=\"/guide/topics/manifest/uses-sdk-element.html#ApiLevels\">"
                + "API level 17</a>"));

    String classHtml =
        Files.readString(docsDir.resolve("reference/test/alpha/PublicApi.html"), UTF_8);
    assertTrue(
        "Expected Added in API level 17 in PublicApi.html:\n" + classHtml,
        classHtml.contains(
            "Added in <a href=\"/guide/topics/manifest/uses-sdk-element.html#ApiLevels\">"
                + "API level 17</a>"));
    assertTrue(
        "Expected API level 35 and R Extensions 4 in PublicApi.html:\n" + classHtml,
        classHtml.contains(
            "Added in <a href=\"/guide/topics/manifest/uses-sdk-element.html#ApiLevels\">"
                + "API level 35</a><br/>Also in <a href=\"/sdkExtensions\">R Extensions 4</a>"));
    assertTrue(
        "Expected minor version 36.1 in PublicApi.html:\n" + classHtml,
        classHtml.contains(
            "Added in <a href=\"/topic/libraries/support-library/revisions.html\">"
                + "version 36.1</a>"));
    assertTrue(
        "Expected Added in API level 21 in PublicApi.html:\n" + classHtml,
        classHtml.contains(
            "Added in <a href=\"/guide/topics/manifest/uses-sdk-element.html#ApiLevels\">"
                + "API level 21</a>"));
    assertTrue(
        "Expected Deprecated in API level 34 in PublicApi.html:\n" + classHtml,
        classHtml.contains("Deprecated in") && classHtml.contains("34</a>"));

    String tocYaml = Files.readString(docsDir.resolve("reference/_toc.yaml"), UTF_8);
    assertTrue(
        "Expected version_added: '17' in _toc.yaml:\n" + tocYaml,
        tocYaml.contains("version_added: '17'"));

    String trailingClassHtml =
        Files.readString(docsDir.resolve("reference/test/zeta/TrailingClass.html"), UTF_8);
    assertFalse(
        "Did not expect Added in label on unversioned TrailingClass:\n" + trailingClassHtml,
        trailingClassHtml.contains("Added in "));
  }

  @Test
  public void metalavaApiSince_navtreeOnly_populatesVersionAdded() throws Exception {
    Path srcRoot = tempFolder.newFolder("navtree_since_src").toPath();
    writeFile(
        srcRoot.resolve("test/nav/package-info.java"),
        """
        /**
         * Nav package docs.
         * @apiSince 19
         */
        package test.nav;
        """);
    writeFile(
        srcRoot.resolve("test/nav/NavApi.java"),
        """
        package test.nav;
        /**
         * Nav API class.
         * @apiSince 23
         */
        public class NavApi {
          public NavApi() {}
        }
        """);

    Path docsDir = tempFolder.newFolder("navtree_since_docs").toPath();
    List<String> args = new ArrayList<>();
    args.addAll(
        Arrays.asList(
            "-sourcepath",
            srcRoot.toString(),
            "-metalavaApiSince",
            "-devsite",
            "-yamlV2",
            "-navtreeonly",
            "-toroot",
            "/"));
    args.addAll(findJavaFiles(srcRoot));
    runWithDocs(docsDir, args);

    String tocYaml = Files.readString(docsDir.resolve("reference/_toc.yaml"), UTF_8);
    assertTrue(
        "Expected package version_added: '19' in _toc.yaml:\n" + tocYaml,
        tocYaml.contains("version_added: '19'"));
    assertTrue(
        "Expected class version_added: '23' in _toc.yaml:\n" + tocYaml,
        tocYaml.contains("version_added: '23'"));
  }

  @Test
  public void metalavaApiSince_classOnlyApiSinceWithoutPackageInfo_rendersApiLevel()
      throws Exception {
    Path srcRoot = tempFolder.newFolder("class_only_since_src").toPath();
    writeFile(
        srcRoot.resolve("test/nopkg/ClassOnlyApi.java"),
        """
        package test.nopkg;
        /**
         * Class annotated with @apiSince without a package-info.java.
         * @apiSince 29
         */
        public class ClassOnlyApi {
          public ClassOnlyApi() {}
        }
        """);

    Path docsDir = tempFolder.newFolder("class_only_since_docs").toPath();
    List<String> args = new ArrayList<>();
    args.addAll(
        Arrays.asList(
            "-sourcepath",
            srcRoot.toString(),
            "-metalavaApiSince",
            "-devsite",
            "-toroot",
            "/",
            "-hdf",
            "dac",
            "true"));
    args.addAll(findJavaFiles(srcRoot));
    runWithDocs(docsDir, args);

    String classHtml =
        Files.readString(docsDir.resolve("reference/test/nopkg/ClassOnlyApi.html"), UTF_8);
    assertTrue(
        "Expected Added in API level 29 in ClassOnlyApi.html:\n" + classHtml,
        classHtml.contains(
            "Added in <a href=\"/guide/topics/manifest/uses-sdk-element.html#ApiLevels\">"
                + "API level 29</a>"));
  }

  @Test
  public void metalavaApiSince_withoutAnyApiSinceTags_omitsApiLevelLabels() throws Exception {
    Path srcRoot = tempFolder.newFolder("no_since_src").toPath();
    writeFile(
        srcRoot.resolve("test/unversioned/PlainApi.java"),
        """
        package test.unversioned;
        /** Plain class without any @apiSince tags. */
        public class PlainApi {
          public PlainApi() {}
          public void doWork() {}
        }
        """);

    Path docsDir = tempFolder.newFolder("no_since_docs").toPath();
    List<String> args = new ArrayList<>();
    args.addAll(
        Arrays.asList(
            "-sourcepath",
            srcRoot.toString(),
            "-metalavaApiSince",
            "-devsite",
            "-toroot",
            "/",
            "-hdf",
            "dac",
            "true"));
    args.addAll(findJavaFiles(srcRoot));
    runWithDocs(docsDir, args);

    String packagesHtml = Files.readString(docsDir.resolve("reference/packages.html"), UTF_8);
    assertFalse(
        "Did not expect data-version-added in packages.html:\n" + packagesHtml,
        packagesHtml.contains("data-version-added="));
    String classHtml =
        Files.readString(docsDir.resolve("reference/test/unversioned/PlainApi.html"), UTF_8);
    assertFalse(
        "Did not expect Added in label in PlainApi.html:\n" + classHtml,
        classHtml.contains("Added in "));
  }
}
