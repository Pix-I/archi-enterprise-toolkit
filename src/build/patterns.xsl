<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/patterns.json ($config, a URL) into patterns.xml, which the plugin
  reads at runtime, and copies the patterns model it names into the jar as
  patterns.archimate ($out, the URL of that copy):

    <patterns>
       <pattern name="Phone to back-end" view="id-..." source="ApplicationComponent" target="ApplicationComponent"/>
       <stack name="Java anonymous" view="id-..." source="ApplicationComponent">
          <match key="technology-stack" value="java"/>
       </stack>
       <viewTemplate name="Technical frame" view="id-..." diagramType="Technical Architecture Diagram"/>
    </patterns>

  The JSON file:
    { "archimate.model": "patterns.archimate" }

  "archimate.model" is an Archi model (.archimate), relative to the JSON file's folder
  (or absolute). Each ArchiMate view in it with a "template" property is a template, named
  after the view: "pattern", "technology-stack" or "view". A view without the property is
  skipped (the build names it). On a pattern view, one element
  must be named {source} and one {target}: they stand for the two ends of the relationship
  the pattern is applied to. On a technology-stack view, one element is named {source} and
  none {target}: its properties (at least one) are what an element must have for the
  template to fit it. A view template ("view") has a "diagramType" property, a diagram type
  of diagram-types.json ($diagramTypesFile), at most one per diagram type, and no {source}
  or {target}: Generate copies its figures onto every view of that type it generates.
  View names must be unique (case ignored).

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      xmlns:f="urn:local"
      exclude-result-prefixes="#all">
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:param name="config" as="xs:string" required="yes"/>
   <xsl:param name="out" as="xs:string" required="yes"/>
   <xsl:param name="diagramTypesFile" as="xs:string" required="yes"/>

   <xsl:include href="diagram-types-common.xsl"/>
   <xsl:variable name="diagramTypes" select="f:diagramTypes($diagramTypesFile)"/>

   <xsl:template match="/">
      <xsl:variable name="json" as="item()?">
         <xsl:try select="parse-json(unparsed-text($config, 'UTF-8'))">
            <xsl:catch>
               <xsl:message terminate="yes">patterns.json: the file is not valid JSON: <xsl:value-of select="$err:description"/></xsl:message>
            </xsl:catch>
         </xsl:try>
      </xsl:variable>
      <xsl:if test="not($json instance of map(*)) or not($json?('archimate.model') instance of xs:string)
                    or normalize-space($json?('archimate.model')) = ''">
         <xsl:message terminate="yes">patterns.json: the file must be an object with "archimate.model": the patterns model (.archimate), relative to config/model/.</xsl:message>
      </xsl:if>

      <xsl:variable name="file" select="normalize-space($json?('archimate.model'))"/>
      <!-- a relative path is resolved against the JSON file's folder; spaces and other characters are encoded -->
      <xsl:variable name="relative" select="string-join(for $part in tokenize(replace($file, '\\', '/'), '/') return encode-for-uri($part), '/')"/>
      <xsl:variable name="url" select="if (matches($file, '^(/|[A-Za-z]:[\\/])')) then 'file:' || (if (starts-with($file, '/')) then '' else '/') || $relative else resolve-uri($relative, $config)"/>
      <xsl:variable name="label" select="'patterns.json: &quot;archimate.model&quot; (' || $file || ')'"/>

      <xsl:if test="not(unparsed-text-available($url)) and not(doc-available($url))">
         <xsl:message terminate="yes"><xsl:value-of select="$label"/>: the file doesn't exist (paths are relative to config/model/).</xsl:message>
      </xsl:if>
      <xsl:variable name="model" as="document-node()?">
         <xsl:try select="doc($url)">
            <xsl:catch>
               <xsl:message terminate="yes"><xsl:value-of select="$label"/>: the file can't be read as an Archi model. A model with images is saved by Archi as an archive: remove the images from the patterns model and save it again. (<xsl:value-of select="$err:description"/>)</xsl:message>
            </xsl:catch>
         </xsl:try>
      </xsl:variable>
      <xsl:if test="not($model/*:model)">
         <xsl:message terminate="yes"><xsl:value-of select="$label"/>: the file is not an Archi model.</xsl:message>
      </xsl:if>

      <xsl:variable name="allViews" select="$model//element[@xsi:type = 'archimate:ArchimateDiagramModel']"/>
      <xsl:if test="empty($allViews)">
         <xsl:message terminate="yes"><xsl:value-of select="$label"/>: the model has no views. Each view with a "template" property is a template, named after it.</xsl:message>
      </xsl:if>
      <!-- a view without a "template" property is skipped (a draft, a test view...) -->
      <xsl:variable name="views" select="$allViews[property[lower-case(normalize-space(@key)) = 'template']]"/>
      <xsl:for-each select="$allViews except $views">
         <xsl:message><xsl:value-of select="$label"/>: the view "<xsl:value-of select="normalize-space(@name)"/>" has no "template" property: skipped.</xsl:message>
      </xsl:for-each>

      <patterns>
         <xsl:for-each select="$views">
            <xsl:variable name="name" select="normalize-space(@name)"/>
            <xsl:variable name="where" select="$label || ': the view &quot;' || $name || '&quot;'"/>
            <xsl:if test="$name = ''">
               <xsl:message terminate="yes"><xsl:value-of select="$label"/>: a view with a "template" property has no name. Each template is named after its view.</xsl:message>
            </xsl:if>
            <xsl:if test="count($views[lower-case(normalize-space(@name)) = lower-case($name)]) > 1">
               <xsl:message terminate="yes"><xsl:value-of select="$label"/>: two template views are named "<xsl:value-of select="$name"/>" (case ignored). Each template is named after its view, so the names must differ.</xsl:message>
            </xsl:if>
            <!-- the elements drawn on the view -->
            <xsl:variable name="drawn" select="for $id in distinct-values(.//child/@archimateElement) return $model//element[@id = $id]"/>
            <xsl:variable name="sources" select="$drawn[normalize-space(@name) = '{source}']"/>
            <xsl:variable name="targets" select="$drawn[normalize-space(@name) = '{target}']"/>
            <xsl:variable name="templates" select="property[lower-case(normalize-space(@key)) = 'template']"/>
            <xsl:variable name="template" select="lower-case(normalize-space($templates[1]/@value))"/>
            <xsl:if test="count($templates) != 1 or not($template = ('pattern', 'technology-stack', 'view'))">
               <xsl:message terminate="yes"><xsl:value-of select="$where"/> needs one "template" property, "pattern", "technology-stack" or "view" (in Archi: select the view, Properties tab, Properties). Remove the property to skip the view.</xsl:message>
            </xsl:if>
            <xsl:choose>
               <xsl:when test="$template = 'view'">
                  <xsl:if test="exists($sources) or exists($targets)">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> (a view template) can't have elements named {source} or {target}: it is copied as it is.</xsl:message>
                  </xsl:if>
                  <xsl:variable name="typed" select="property[lower-case(normalize-space(@key)) = 'diagramtype']"/>
                  <xsl:if test="count($typed) != 1">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> (a view template) needs one "diagramType" property: the diagram type of the views it is used for.</xsl:message>
                  </xsl:if>
                  <xsl:variable name="type" select="f:typeName(string($typed/@value), $where || ' (diagramType)', $diagramTypes)"/>
                  <xsl:variable name="same" select="$views[property[lower-case(normalize-space(@key)) = 'template' and lower-case(normalize-space(@value)) = 'view']
                        and property[lower-case(normalize-space(@key)) = 'diagramtype' and f:typeKey(@value) = f:typeKey($type)]]"/>
                  <xsl:if test="count($same) > 1">
                     <xsl:message terminate="yes"><xsl:value-of select="$label"/>: the views <xsl:value-of select="for $v in $same return '&quot;' || normalize-space($v/@name) || '&quot;'" separator=", "/> are all view templates of "<xsl:value-of select="$type"/>": keep one per diagram type.</xsl:message>
                  </xsl:if>
                  <viewTemplate name="{$name}" view="{@id}" diagramType="{$type}"/>
               </xsl:when>
               <xsl:when test="$template = 'pattern'">
                  <xsl:if test="count($sources) != 1 or count($targets) != 1">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> (a pattern) must have exactly one element named {source} and one named {target} (it has <xsl:value-of select="count($sources)"/> and <xsl:value-of select="count($targets)"/>).</xsl:message>
                  </xsl:if>
                  <xsl:if test="count(.//child[@archimateElement = $sources/@id]) > 1 or count(.//child[@archimateElement = $targets/@id]) > 1">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> draws {source} or {target} more than once: draw each of them once.</xsl:message>
                  </xsl:if>
                  <pattern name="{$name}" view="{@id}"
                        source="{substring-after($sources/@xsi:type, ':')}"
                        target="{substring-after($targets/@xsi:type, ':')}"/>
               </xsl:when>
               <xsl:otherwise>
                  <xsl:if test="count($sources) != 1 or count($targets) != 0">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> (a technology stack) must have exactly one element named {source} and none named {target} (it has <xsl:value-of select="count($sources)"/> and <xsl:value-of select="count($targets)"/>).</xsl:message>
                  </xsl:if>
                  <xsl:if test="count(.//child[@archimateElement = $sources/@id]) > 1">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> draws {source} more than once: draw it once.</xsl:message>
                  </xsl:if>
                  <xsl:variable name="match" select="$sources/property[normalize-space(@key) != '' and normalize-space(@value) != '']"/>
                  <xsl:if test="empty($match)">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> (a technology stack): give {source} the properties an element must have for the template to fit it, e.g. technology-stack = java.</xsl:message>
                  </xsl:if>
                  <stack name="{$name}" view="{@id}" source="{substring-after($sources/@xsi:type, ':')}">
                     <xsl:for-each select="$match">
                        <match key="{normalize-space(@key)}" value="{normalize-space(@value)}"/>
                     </xsl:for-each>
                  </stack>
               </xsl:otherwise>
            </xsl:choose>
         </xsl:for-each>
      </patterns>

      <xsl:result-document href="{$out}" method="xml" encoding="UTF-8" indent="no">
         <xsl:copy-of select="$model"/>
      </xsl:result-document>
   </xsl:template>
</xsl:stylesheet>
