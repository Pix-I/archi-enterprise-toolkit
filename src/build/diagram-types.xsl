<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/views/diagram-types.json ($diagramTypesFile, a URL) into diagram-types.xml,
  which the plugin reads at runtime (Archi Toolbox > Generate):

    <diagramTypes>
       <diagramType name="Business support" description="...">
          <connected name="Application architecture"/>
       </diagramType>
    </diagramTypes>

  See diagram-types-common.xsl for the file and its checks.

  XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:f="urn:local"
      exclude-result-prefixes="#all">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:include href="diagram-types-common.xsl"/>

   <xsl:param name="diagramTypesFile" as="xs:string" required="yes"/>

   <xsl:template match="/">
      <diagramTypes>
         <xsl:for-each select="f:diagramTypes($diagramTypesFile)">
            <diagramType name="{?name}" description="{?description}">
               <xsl:for-each select="?connected">
                  <connected name="{.}"/>
               </xsl:for-each>
            </diagramType>
         </xsl:for-each>
      </diagramTypes>
   </xsl:template>
</xsl:stylesheet>
