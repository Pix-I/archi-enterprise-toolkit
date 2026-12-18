<?xml version="1.0" encoding="UTF-8"?>
<!--
  Patterns are technical patterns or application patterns since 1.144.0: every template that
  was "pattern" before is a technical pattern. Run at every build (pom.xml, execution
  migrate-pattern-kinds), before the patterns are read: it finds the patterns model that
  config/model/patterns/patterns.json ($config) names and writes, as its result,

    model.path=<the model's file>
    legacy.patterns=<how many views, groupings and folders still have template = pattern>

  The build then turns those values into "technical-pattern" in the file itself (keeping a
  copy), and leaves the rest of the file as it is. Nothing is written when the model can't be
  read (patterns.xsl says why).

  XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config"
      exclude-result-prefixes="#all">

   <xsl:include href="errors.xsl"/>
   <xsl:output method="text" encoding="UTF-8"/>

   <!-- config/model/patterns/patterns.json (a URL): names the patterns model -->
   <xsl:param name="config" as="xs:string" required="yes"/>

   <xsl:template match="/">
      <xsl:variable name="json" as="item()?">
         <xsl:try select="cfg:json($config)">
            <xsl:catch select="()"/>
         </xsl:try>
      </xsl:variable>
      <xsl:variable name="file" select="if ($json instance of map(*) and $json?('archimate.model') instance of xs:string)
            then normalize-space($json?('archimate.model')) else ''"/>
      <xsl:if test="$file != ''">
         <!-- resolved as patterns.xsl does -->
         <xsl:variable name="parts" select="tokenize(replace($file, '\\', '/'), '/')"/>
         <xsl:variable name="relative" select="string-join(for $i in 1 to count($parts) return
               if ($i = 1 and matches($parts[1], '^[A-Za-z]:$')) then $parts[1] else encode-for-uri($parts[$i]), '/')"/>
         <xsl:variable name="url" select="if (matches($file, '^(/|[A-Za-z]:[\\/])')) then 'file:' || (if (starts-with($file, '/')) then '' else '/') || $relative else resolve-uri($relative, $config)"/>
         <xsl:if test="doc-available($url)">
            <xsl:variable name="legacy" select="doc($url)//(element[@xsi:type = ('archimate:ArchimateDiagramModel', 'archimate:Grouping')] | folder)
                  /property[lower-case(normalize-space(@key)) = 'template' and lower-case(normalize-space(@value)) = 'pattern']"/>
            <xsl:value-of select="'model.path=' || replace(replace(replace(replace($url, '^file:/+([A-Za-z]:)', '$1'), '^file:/*', '/'), '%20', ' '), '\\', '\\\\')"/>
            <xsl:text>&#10;</xsl:text>
            <xsl:value-of select="'legacy.patterns=' || count($legacy)"/>
            <xsl:text>&#10;</xsl:text>
         </xsl:if>
      </xsl:if>
   </xsl:template>
</xsl:stylesheet>
