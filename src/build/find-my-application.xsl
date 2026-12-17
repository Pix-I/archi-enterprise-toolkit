<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns the applications CSV ($applications, a URL: config/model/applications.csv, or the file
  given with -Dapplications.file) and config/model/find-my-application.json ($config, a URL)
  into find-my-application.xml, which Find my application reads at runtime:

    <findMyApplication file="applications.csv" suggestions="10" minScore="0.05">
       <application name="CRM" backstage="component:default/crm">
          <definition>Keeps the customers, their contacts and the history of what was sold to them.</definition>
          <field name="owner">Sales IT</field>
       </application>
    </findMyApplication>

  The JSON file (every key optional):
    {
      "nameColumn": "name",               the column with the application's name
      "definitionColumn": "definition",   the column with what it does (matched with the name)
      "backstageColumn": "backstage",     a Backstage reference, e.g. component:default/crm (optional column)
      "separator": "auto",                ",", ";", "tab" or "auto" (the most frequent of them in the first line)
      "suggestions": 10,                  how many applications the window lists
      "minScore": 0.05                    the lowest score listed (0 to 1)
    }

  The CSV: a first line naming the columns (case and extra spaces ignored), then one
  application per line. A value can be quoted ("..."), with "" for a quote, to hold the
  separator or line breaks. The other columns are kept and shown in the window. A row without
  a name is skipped, and so is a second row with the same name (case and extra spaces
  ignored), with a warning. No CSV: the plugin is built without applications (a note says so).

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:f="urn:local"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:param name="config" as="xs:string" required="yes"/>
   <xsl:param name="applications" as="xs:string" required="yes"/>

   <xsl:variable name="fileName" select="replace(tokenize($applications, '/')[last()], '%20', ' ')"/>

   <xsl:template match="/">
      <xsl:variable name="settings" select="cfg:json($config)"/>
      <xsl:if test="not($settings instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: the file must be an object, e.g. { "nameColumn": "name", "definitionColumn": "definition" }.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="known" select="('nameColumn', 'definitionColumn', 'backstageColumn', 'separator', 'suggestions', 'minScore')"/>
      <xsl:for-each select="map:keys($settings)[not(. = $known)]" xmlns:map="http://www.w3.org/2005/xpath-functions/map">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "<xsl:value-of select="."/>" is not a setting. Use <xsl:value-of select="$known" separator=", "/>.</xsl:with-param></xsl:call-template>
      </xsl:for-each>
      <xsl:for-each select="('nameColumn', 'definitionColumn', 'backstageColumn', 'separator')">
         <xsl:if test="exists($settings(.)) and not($settings(.) instance of xs:string)">
            <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "<xsl:value-of select="."/>" must be text.</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <xsl:variable name="nameColumn" select="f:key(($settings?nameColumn, 'name')[1])"/>
      <xsl:variable name="definitionColumn" select="f:key(($settings?definitionColumn, 'definition')[1])"/>
      <xsl:variable name="backstageColumn" select="f:key(($settings?backstageColumn, 'backstage')[1])"/>
      <xsl:variable name="suggestions" select="($settings?suggestions, 10e0)[1]"/>
      <xsl:if test="not($suggestions instance of xs:double) or $suggestions lt 1 or $suggestions != floor($suggestions)">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "suggestions" must be a whole number of at least 1 (how many applications are listed), not <xsl:value-of select="$suggestions"/>.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="minScore" select="($settings?minScore, 0.05e0)[1]"/>
      <xsl:if test="not($minScore instance of xs:double) or $minScore lt 0 or $minScore gt 1">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "minScore" must be a number from 0 to 1, not <xsl:value-of select="$minScore"/>.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="separatorSetting" select="lower-case(normalize-space(($settings?separator, 'auto')[1]))"/>
      <xsl:if test="not($separatorSetting = (',', ';', 'tab', 'auto'))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">find-my-application.json: "separator" must be ",", ";", "tab" or "auto", not "<xsl:value-of select="$separatorSetting"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>

      <findMyApplication file="{$fileName}" suggestions="{$suggestions}" minScore="{$minScore}">
         <xsl:choose>
            <xsl:when test="not(unparsed-text-available($applications, 'UTF-8'))">
               <xsl:call-template name="config-note"><xsl:with-param name="text">No applications CSV (<xsl:value-of select="$fileName"/>): Find my application has no applications. Put them in config/model/applications.csv, or build with -Dapplications.file=&lt;your CSV&gt;.</xsl:with-param></xsl:call-template>
            </xsl:when>
            <xsl:otherwise>
               <xsl:variable name="text" select="replace(unparsed-text($applications, 'UTF-8'), '^&#xFEFF;', '')"/>
               <xsl:variable name="firstLine" select="tokenize($text, '\r?\n|\r')[1]"/>
               <xsl:variable name="separator" select="if ($separatorSetting = 'tab') then '&#9;'
                     else if ($separatorSetting != 'auto') then $separatorSetting
                     else (for $s in (',', ';', '&#9;') return $s)[string-length($firstLine) - string-length(replace($firstLine, ., '')) = max(for $c in (',', ';', '&#9;') return string-length($firstLine) - string-length(replace($firstLine, $c, '')))][1]"/>
               <xsl:variable name="rows" select="f:rows($text, $separator)[some $v in ?* satisfies normalize-space($v) != '']"/>
               <xsl:variable name="header" select="for $h in $rows[1]?* return f:key($h)"/>
               <xsl:variable name="nameAt" select="index-of($header, $nameColumn)[1]"/>
               <xsl:variable name="definitionAt" select="index-of($header, $definitionColumn)[1]"/>
               <xsl:variable name="backstageAt" select="index-of($header, $backstageColumn)[1]"/>
               <xsl:if test="empty($nameAt) or empty($definitionAt)">
                  <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$fileName"/>: the first line must name the columns, with a "<xsl:value-of select="$nameColumn"/>" and a "<xsl:value-of select="$definitionColumn"/>" column (nameColumn and definitionColumn in find-my-application.json); it has <xsl:value-of select="for $h in $header return '&quot;' || $h || '&quot;'" separator=", "/> (separated by "<xsl:value-of select="if ($separator = '&#9;') then 'tab' else $separator"/>").</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:variable name="names" select="for $row in $rows[position() gt 1] return f:key(f:cell($row, $nameAt))"/>
               <xsl:for-each select="$rows[position() gt 1]">
                  <xsl:variable name="row" select="."/>
                  <xsl:variable name="line" select="position() + 1"/>
                  <xsl:variable name="name" select="normalize-space(f:cell($row, $nameAt))"/>
                  <xsl:choose>
                     <xsl:when test="$name = ''">
                        <xsl:call-template name="config-warning"><xsl:with-param name="text"><xsl:value-of select="$fileName"/>: row <xsl:value-of select="$line"/> has no <xsl:value-of select="$nameColumn"/>, so it was left out.</xsl:with-param></xsl:call-template>
                     </xsl:when>
                     <xsl:when test="index-of($names, f:key($name))[1] lt position()">
                        <xsl:call-template name="config-warning"><xsl:with-param name="text"><xsl:value-of select="$fileName"/>: row <xsl:value-of select="$line"/> repeats the application "<xsl:value-of select="$name"/>", so it was left out (the first one is kept).</xsl:with-param></xsl:call-template>
                     </xsl:when>
                     <xsl:otherwise>
                        <application name="{$name}">
                           <xsl:if test="exists($backstageAt) and normalize-space(f:cell($row, $backstageAt)) != ''">
                              <xsl:attribute name="backstage" select="normalize-space(f:cell($row, $backstageAt))"/>
                           </xsl:if>
                           <definition><xsl:value-of select="normalize-space(f:cell($row, $definitionAt))"/></definition>
                           <xsl:for-each select="1 to count($header)">
                              <xsl:if test="not(. = ($nameAt, $definitionAt, $backstageAt)) and $header[current()] != ''">
                                 <field name="{normalize-space($rows[1]?(current()))}"><xsl:value-of select="normalize-space(f:cell($row, .))"/></field>
                              </xsl:if>
                           </xsl:for-each>
                        </application>
                     </xsl:otherwise>
                  </xsl:choose>
               </xsl:for-each>
               <xsl:call-template name="config-note"><xsl:with-param name="text">Find my application: <xsl:value-of select="count($rows) - 1"/> rows read from <xsl:value-of select="$fileName"/>.</xsl:with-param></xsl:call-template>
            </xsl:otherwise>
         </xsl:choose>
      </findMyApplication>
   </xsl:template>

   <!-- A column name as compared: lower case, spaces collapsed -->
   <xsl:function name="f:key" as="xs:string">
      <xsl:param name="text"/>
      <xsl:sequence select="lower-case(normalize-space(string($text)))"/>
   </xsl:function>

   <!-- A row's value at a column (1-based), or '' when the row is shorter -->
   <xsl:function name="f:cell" as="xs:string">
      <xsl:param name="row" as="array(xs:string)"/>
      <xsl:param name="at" as="xs:integer?"/>
      <xsl:sequence select="if (exists($at) and $at le array:size($row)) then $row($at) else ''" xmlns:array="http://www.w3.org/2005/xpath-functions/array"/>
   </xsl:function>

   <!--
     The CSV's rows, each an array of its values: a value is quoted ("...", "" for a quote,
     separators and line breaks kept) or plain; rows end at line breaks outside quotes.
   -->
   <xsl:function name="f:rows" as="array(xs:string)*">
      <xsl:param name="text" as="xs:string"/>
      <xsl:param name="separator" as="xs:string"/>
      <xsl:variable name="sep" select="if ($separator = '&#9;') then '\t' else $separator"/>
      <xsl:variable name="tokens" as="element()*">
         <xsl:analyze-string select="$text" regex="&quot;((?:[^&quot;]|&quot;&quot;)*)&quot;|\r\n|\n|\r|{$sep}|[^{$sep}&quot;\r\n]+">
            <xsl:matching-substring>
               <xsl:choose>
                  <xsl:when test="starts-with(., '&quot;')"><v><xsl:value-of select="replace(regex-group(1), '&quot;&quot;', '&quot;')"/></v></xsl:when>
                  <xsl:when test="matches(., '^[\r\n]+$')"><nl/></xsl:when>
                  <xsl:when test=". = $separator"><sep/></xsl:when>
                  <xsl:otherwise><v><xsl:value-of select="."/></v></xsl:otherwise>
               </xsl:choose>
            </xsl:matching-substring>
            <!-- a stray quote: kept as written -->
            <xsl:non-matching-substring><v><xsl:value-of select="."/></v></xsl:non-matching-substring>
         </xsl:analyze-string>
      </xsl:variable>
      <xsl:iterate select="$tokens">
         <xsl:param name="field" as="xs:string" select="''"/>
         <xsl:param name="fields" as="xs:string*" select="()"/>
         <xsl:on-completion>
            <xsl:if test="exists($fields) or $field != ''">
               <xsl:sequence select="array{ $fields, $field }"/>
            </xsl:if>
         </xsl:on-completion>
         <xsl:choose>
            <xsl:when test="self::v">
               <xsl:next-iteration><xsl:with-param name="field" select="$field || string(.)"/><xsl:with-param name="fields" select="$fields"/></xsl:next-iteration>
            </xsl:when>
            <xsl:when test="self::sep">
               <xsl:next-iteration><xsl:with-param name="field" select="''"/><xsl:with-param name="fields" select="($fields, $field)"/></xsl:next-iteration>
            </xsl:when>
            <xsl:otherwise>
               <xsl:sequence select="array{ $fields, $field }"/>
               <xsl:next-iteration><xsl:with-param name="field" select="''"/><xsl:with-param name="fields" select="()"/></xsl:next-iteration>
            </xsl:otherwise>
         </xsl:choose>
      </xsl:iterate>
   </xsl:function>
</xsl:stylesheet>
