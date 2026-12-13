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
    </patterns>

  The JSON file:
    { "archimate.model": "patterns.archimate" }

  "archimate.model" is an Archi model (.archimate), relative to the JSON file's folder
  (or absolute). Each ArchiMate view in it is a template, named after the view, and has a
  "template" property: "pattern" or "technology-stack". On a pattern view, one element
  must be named {source} and one {target}: they stand for the two ends of the relationship
  the pattern is applied to. On a technology-stack view, one element is named {source} and
  none {target}: its properties (at least one) are what an element must have for the
  template to fit it. View names must be unique (case ignored).

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      exclude-result-prefixes="#all">
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:param name="config" as="xs:string" required="yes"/>
   <xsl:param name="out" as="xs:string" required="yes"/>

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

      <xsl:variable name="views" select="$model//element[@xsi:type = 'archimate:ArchimateDiagramModel']"/>
      <xsl:if test="empty($views)">
         <xsl:message terminate="yes"><xsl:value-of select="$label"/>: the model has no views. Each view is a pattern, named after it.</xsl:message>
      </xsl:if>

      <patterns>
         <xsl:for-each select="$views">
            <xsl:variable name="name" select="normalize-space(@name)"/>
            <xsl:variable name="where" select="$label || ': the view &quot;' || $name || '&quot;'"/>
            <xsl:if test="$name = ''">
               <xsl:message terminate="yes"><xsl:value-of select="$label"/>: a view has no name. Each view is a pattern, named after it.</xsl:message>
            </xsl:if>
            <xsl:if test="count($views[lower-case(normalize-space(@name)) = lower-case($name)]) > 1">
               <xsl:message terminate="yes"><xsl:value-of select="$label"/>: two views are named "<xsl:value-of select="$name"/>" (case ignored). Each view is a pattern, so the names must differ.</xsl:message>
            </xsl:if>
            <!-- the elements drawn on the view -->
            <xsl:variable name="drawn" select="for $id in distinct-values(.//child/@archimateElement) return $model//element[@id = $id]"/>
            <xsl:variable name="sources" select="$drawn[normalize-space(@name) = '{source}']"/>
            <xsl:variable name="targets" select="$drawn[normalize-space(@name) = '{target}']"/>
            <xsl:variable name="templates" select="property[lower-case(normalize-space(@key)) = 'template']"/>
            <xsl:variable name="template" select="lower-case(normalize-space($templates[1]/@value))"/>
            <xsl:if test="count($templates) != 1 or not($template = ('pattern', 'technology-stack'))">
               <xsl:message terminate="yes"><xsl:value-of select="$where"/> needs one "template" property, "pattern" or "technology-stack" (in Archi: select the view, Properties tab, Properties).</xsl:message>
            </xsl:if>
            <xsl:choose>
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
